package rs.ac.uns.ftn.sep.psp.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import okhttp3.mockwebserver.RecordedRequest;
import rs.ac.uns.ftn.sep.psp.domain.PspTransaction;
import rs.ac.uns.ftn.sep.psp.domain.PspTransactionStatus;
import rs.ac.uns.ftn.sep.psp.notification.OutboxDispatcher;
import rs.ac.uns.ftn.sep.psp.notification.OutboxEvent;
import rs.ac.uns.ftn.sep.psp.notification.OutboxEventStatus;
import tools.jackson.databind.JsonNode;

class OutboxAndReconcilerTest extends PaymentIntegrationTest {

    @Autowired
    private OutboxDispatcher dispatcher;
    @Autowired
    private PaymentReconciler reconciler;
    @Autowired
    private PaymentProperties properties;

    @Test
    void dispatcherSendsSignedWebhookAndRetriesAfterFailure() throws Exception {
        PayingMerchant merchant = createCardMerchant();
        PspTransaction transaction = pendingCardPayment(merchant);
        mvc.perform(bankCallback(merchant, transaction, "RESERVED", merchant.bankKey())).andExpect(status().isOk());
        OutboxEvent event = outboxOf(transaction).get(0);

        SHOP_FAILURES.put(event.getId().toString(), new java.util.concurrent.atomic.AtomicInteger(1));
        dispatcher.dispatch();
        OutboxEvent afterFailure = outboxRepository.findById(event.getId()).orElseThrow();
        assertThat(afterFailure.getStatus()).isEqualTo(OutboxEventStatus.PENDING);
        assertThat(afterFailure.getAttempts()).isEqualTo(1);
        assertThat(afterFailure.getLastError()).isEqualTo("HTTP 500");
        assertThat(afterFailure.getNextAttemptAt()).isAfter(Instant.now().plusSeconds(5));

        jdbcTemplate.update("UPDATE outbox_event SET next_attempt_at = ? WHERE id = ?",
                Timestamp.from(Instant.now().minusSeconds(1)), event.getId());
        dispatcher.dispatch();
        OutboxEvent sent = outboxRepository.findById(event.getId()).orElseThrow();
        assertThat(sent.getStatus()).isEqualTo(OutboxEventStatus.SENT);
        assertThat(sent.getAttempts()).isEqualTo(2);
        assertThat(sent.getSentAt()).isNotNull();

        RecordedRequest webhook = WEBHOOKS.stream()
                .filter(r -> event.getId().toString().equals(r.getHeader("X-Event-Id")))
                .reduce((first, second) -> second).orElseThrow();
        String body = webhook.getBody().clone().readUtf8();
        assertThat(webhook.getPath()).isEqualTo("/api/v1/payments/notifications");
        assertThat(webhook.getHeader("X-Signature"))
                .isEqualTo(hmacSigner.sign(merchant.api().sharedSecret(), webhook.getHeader("X-Timestamp") + "." + body));
        JsonNode payload = json.readTree(body);
        assertThat(payload.get("status").asString()).isEqualTo("SUCCESS");
        assertThat(payload.get("pspTransactionId").asString()).isEqualTo(transaction.getId().toString());
    }

    @Test
    void webhookBecomesFailedAfterLastAttempt() throws Exception {
        PayingMerchant merchant = createCardMerchant();
        PspTransaction transaction = pendingCardPayment(merchant);
        mvc.perform(bankCallback(merchant, transaction, "DECLINED", merchant.bankKey())).andExpect(status().isOk());
        UUID eventId = outboxOf(transaction).get(0).getId();
        SHOP_FAILURES.put(eventId.toString(), new java.util.concurrent.atomic.AtomicInteger(100));
        java.util.List<java.time.Duration> delays = properties.outboxRetryDelays();

        // First send + one retry per configured delay: after the n-th failure the next attempt
        // waits delays[n-1], so every delay is used (including the last one, 1 h by default).
        for (int failure = 1; failure <= delays.size(); failure++) {
            jdbcTemplate.update("UPDATE outbox_event SET next_attempt_at = ? WHERE id = ?",
                    Timestamp.from(Instant.now().minusSeconds(1)), eventId);
            Instant before = Instant.now();
            dispatcher.dispatch();
            OutboxEvent pending = outboxRepository.findById(eventId).orElseThrow();
            assertThat(pending.getStatus()).isEqualTo(OutboxEventStatus.PENDING);
            assertThat(pending.getAttempts()).isEqualTo(failure);
            java.time.Duration delay = delays.get(failure - 1);
            assertThat(pending.getNextAttemptAt()).isAfterOrEqualTo(before.plus(delay).minusSeconds(1))
                    .isBefore(Instant.now().plus(delay).plusSeconds(1));
        }

        // The retry after the last delay also fails -> FAILED.
        jdbcTemplate.update("UPDATE outbox_event SET next_attempt_at = ? WHERE id = ?",
                Timestamp.from(Instant.now().minusSeconds(1)), eventId);
        dispatcher.dispatch();
        OutboxEvent failed = outboxRepository.findById(eventId).orElseThrow();
        assertThat(failed.getStatus()).isEqualTo(OutboxEventStatus.FAILED);
        assertThat(failed.getAttempts()).isEqualTo(delays.size() + 1).isEqualTo(properties.maxWebhookAttempts());
    }

    @Test
    void pendingWithoutCallbackIsReconciledFromBank() throws Exception {
        PayingMerchant merchant = createCardMerchant();
        PspTransaction transaction = pendingCardPayment(merchant);
        BANK_STATUS.put(transaction.getStan(), "{\"status\":\"RESERVED\",\"globalTransactionId\":\"" + UUID.randomUUID()
                + "\",\"acquirerTimestamp\":\"2026-12-01T12:00:00Z\",\"maskedPan\":\"555555******4444\"}");
        jdbcTemplate.update("UPDATE psp_transaction SET updated_at = ? WHERE id = ?",
                Timestamp.from(Instant.now().minusSeconds(600)), transaction.getId());

        reconciler.run();
        PspTransaction updated = reload(transaction);
        assertThat(updated.getStatus()).isEqualTo(PspTransactionStatus.SUCCESS);
        assertThat(updated.getMaskedPan()).isEqualTo("555555******4444");
        assertThat(outboxOf(transaction)).hasSize(1);
    }

    @Test
    void statusQueryReconcilesPendingTransaction() throws Exception {
        PayingMerchant merchant = createCardMerchant();
        PspTransaction transaction = pendingCardPayment(merchant);
        BANK_STATUS.put(transaction.getStan(), "{\"status\":\"DECLINED\",\"globalTransactionId\":\"" + UUID.randomUUID()
                + "\",\"acquirerTimestamp\":\"2026-12-01T12:00:00Z\",\"maskedPan\":\"411111******1111\"}");
        mvc.perform(signed("GET", "/api/v1/payments/" + transaction.getMerchantOrderId() + "/status", merchant.api(), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.paymentMethod").value("CARD"))
                .andExpect(jsonPath("$.maskedPan").value("411111******1111"));
    }

    @Test
    void expiredCreatedTransactionBecomesExpired() throws Exception {
        PayingMerchant merchant = createCardMerchant();
        JsonNode initiated = initiate(merchant, "240.00", UUID.randomUUID());
        UUID id = UUID.fromString(initiated.get("pspTransactionId").asString());
        jdbcTemplate.update("UPDATE psp_transaction SET expires_at = ? WHERE id = ?",
                Timestamp.from(Instant.now().minusSeconds(1)), id);
        reconciler.run();
        assertThat(transactionRepository.findById(id).orElseThrow().getStatus()).isEqualTo(PspTransactionStatus.EXPIRED);
    }

    @Test
    void pendingExpiresOnlyAfterProviderDeadline() throws Exception {
        PayingMerchant merchant = createCardMerchant();
        PspTransaction withinDeadline = pendingCardPayment(merchant);
        PspTransaction pastDeadline = pendingCardPayment(merchant);
        Timestamp old = Timestamp.from(Instant.now().minusSeconds(600));
        jdbcTemplate.update("UPDATE psp_transaction SET updated_at = ? WHERE id IN (?, ?)", old,
                withinDeadline.getId(), pastDeadline.getId());
        jdbcTemplate.update("UPDATE psp_transaction SET expires_at = ? WHERE id = ?",
                Timestamp.from(Instant.now().minusSeconds(60L * (properties.reconcileAfterMinutes() + 1))),
                pastDeadline.getId());

        reconciler.run(); // bank answers CREATED for both
        assertThat(reload(withinDeadline).getStatus()).isEqualTo(PspTransactionStatus.PENDING);
        assertThat(reload(pastDeadline).getStatus()).isEqualTo(PspTransactionStatus.EXPIRED);
        Optional<OutboxEvent> event = outboxOf(pastDeadline).stream().findFirst();
        assertThat(event).isPresent();
    }
}
