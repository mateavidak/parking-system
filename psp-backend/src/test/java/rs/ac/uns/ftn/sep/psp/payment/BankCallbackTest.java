package rs.ac.uns.ftn.sep.psp.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;

import rs.ac.uns.ftn.sep.psp.domain.PspTransaction;
import rs.ac.uns.ftn.sep.psp.domain.PspTransactionStatus;
import rs.ac.uns.ftn.sep.psp.notification.OutboxEvent;
import rs.ac.uns.ftn.sep.psp.notification.OutboxEventStatus;
import tools.jackson.databind.JsonNode;

class BankCallbackTest extends PaymentIntegrationTest {

    @Test
    void reservedCallbackMakesTransactionSuccessfulWithMaskedPanAndWebhook() throws Exception {
        PayingMerchant merchant = createCardMerchant();
        PspTransaction transaction = pendingCardPayment(merchant);
        mvc.perform(bankCallback(merchant, transaction, "RESERVED", merchant.bankKey())).andExpect(status().isOk());

        PspTransaction updated = reload(transaction);
        assertThat(updated.getStatus()).isEqualTo(PspTransactionStatus.SUCCESS);
        assertThat(updated.getMaskedPan()).isEqualTo("411111******1111");
        assertThat(updated.getGlobalTransactionId()).isNotBlank();
        assertThat(updated.getAcquirerTimestamp()).isNotNull();

        assertThat(outboxOf(transaction)).hasSize(1);
        OutboxEvent event = outboxOf(transaction).get(0);
        assertThat(event.getStatus()).isEqualTo(OutboxEventStatus.PENDING);
        assertThat(event.getEventType()).isEqualTo("PAYMENT_STATUS_CHANGED");
        JsonNode payload = json.readTree(event.getPayload());
        assertThat(payload.get("eventId").asString()).isEqualTo(event.getId().toString());
        assertThat(payload.get("status").asString()).isEqualTo("SUCCESS");
        assertThat(payload.get("paymentMethod").asString()).isEqualTo("CARD");
        assertThat(payload.get("maskedPan").asString()).isEqualTo("411111******1111");
        assertThat(payload.get("merchantOrderId").asString()).isEqualTo(transaction.getMerchantOrderId().toString());
    }

    @Test
    void declinedCallbackMakesTransactionFailed() throws Exception {
        PayingMerchant merchant = createCardMerchant();
        PspTransaction transaction = pendingCardPayment(merchant);
        mvc.perform(bankCallback(merchant, transaction, "DECLINED", merchant.bankKey())).andExpect(status().isOk());
        assertThat(reload(transaction).getStatus()).isEqualTo(PspTransactionStatus.FAILED);
    }

    @Test
    void expiredAndErrorCallbacksAreMapped() throws Exception {
        PayingMerchant merchant = createCardMerchant();
        PspTransaction expired = pendingCardPayment(merchant);
        mvc.perform(bankCallback(merchant, expired, "EXPIRED", merchant.bankKey())).andExpect(status().isOk());
        assertThat(reload(expired).getStatus()).isEqualTo(PspTransactionStatus.EXPIRED);
        PspTransaction error = pendingCardPayment(merchant);
        mvc.perform(bankCallback(merchant, error, "ERROR", merchant.bankKey())).andExpect(status().isOk());
        assertThat(reload(error).getStatus()).isEqualTo(PspTransactionStatus.ERROR);
    }

    @Test
    void wrongSignatureIsRejected() throws Exception {
        PayingMerchant merchant = createCardMerchant();
        PspTransaction transaction = pendingCardPayment(merchant);
        mvc.perform(bankCallback(merchant, transaction, "RESERVED", "pogresan-kljuc"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Neuspešna autentifikacija zahteva"));
        assertThat(reload(transaction).getStatus()).isEqualTo(PspTransactionStatus.PENDING);
        assertThat(outboxOf(transaction)).isEmpty();
        assertThat(auditLogRepository.findAll()).anyMatch(a -> "PLUGIN_CALLBACK".equals(a.getAction())
                && a.getOutcome() == rs.ac.uns.ftn.sep.psp.domain.AuditOutcome.FAILURE
                && transaction.getId().toString().equals(a.getEntityId()));
    }

    @Test
    void callbackFromAnotherBankMerchantIsRejected() throws Exception {
        PayingMerchant merchant = createCardMerchant();
        PayingMerchant other = createCardMerchant();
        PspTransaction transaction = pendingCardPayment(merchant);
        mvc.perform(bankCallback(other, transaction, "RESERVED", other.bankKey())).andExpect(status().isUnauthorized());
        assertThat(reload(transaction).getStatus()).isEqualTo(PspTransactionStatus.PENDING);
    }

    @Test
    void repeatedCallbackChangesNothing() throws Exception {
        PayingMerchant merchant = createCardMerchant();
        PspTransaction transaction = pendingCardPayment(merchant);
        mvc.perform(bankCallback(merchant, transaction, "RESERVED", merchant.bankKey())).andExpect(status().isOk());
        String gtid = reload(transaction).getGlobalTransactionId();
        mvc.perform(bankCallback(merchant, transaction, "DECLINED", merchant.bankKey())).andExpect(status().isOk());
        PspTransaction updated = reload(transaction);
        assertThat(updated.getStatus()).isEqualTo(PspTransactionStatus.SUCCESS);
        assertThat(updated.getGlobalTransactionId()).isEqualTo(gtid);
        assertThat(outboxOf(transaction)).hasSize(1);
    }
}
