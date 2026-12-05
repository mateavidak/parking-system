package rs.ac.uns.ftn.sep.psp.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import rs.ac.uns.ftn.sep.psp.domain.PspTransaction;
import rs.ac.uns.ftn.sep.psp.domain.PspTransactionStatus;

class QrCheckoutTest extends PaymentIntegrationTest {
    @Autowired
    private PaymentReconciler reconciler;

    @Test
    void checkoutRedirectsToBankAndQrCallbackQueuesOneParkingNotification() throws Exception {
        var merchant = createPayingMerchant(Map.of("QR", true));
        var transaction = selectQr(merchant);
        mvc.perform(bankCallback(merchant, transaction, "RESERVED", merchant.bankKey(), "CARD"))
                .andExpect(status().isUnauthorized());
        mvc.perform(bankCallback(merchant, transaction, "RESERVED", "invalid-key"))
                .andExpect(status().isUnauthorized());
        assertThat(reload(transaction).getStatus()).isEqualTo(PspTransactionStatus.PENDING);
        mvc.perform(bankCallback(merchant, transaction, "RESERVED", merchant.bankKey()))
                .andExpect(status().isOk());
        mvc.perform(bankCallback(merchant, transaction, "RESERVED", merchant.bankKey()))
                .andExpect(status().isOk());

        assertThat(reload(transaction).getStatus()).isEqualTo(PspTransactionStatus.SUCCESS);
        assertThat(reload(transaction).getMaskedPan()).isNull();
        assertThat(outboxOf(transaction)).singleElement().satisfies(event -> {
            var payload = json.readTree(event.getPayload());
            assertThat(payload.path("paymentMethod").asString()).isEqualTo("QR");
            assertThat(payload.path("status").asString()).isEqualTo("SUCCESS");
        });
    }

    @Test
    void reconcilesQrWhenBankCallbackDoesNotArrive() throws Exception {
        var transaction = selectQr(createPayingMerchant(Map.of("QR", true)));
        BANK_STATUS.put(transaction.getStan(), json.writeValueAsString(Map.of(
                "status", "RESERVED", "globalTransactionId", UUID.randomUUID().toString(),
                "acquirerTimestamp", Instant.now().toString())));
        try {
            reconciler.reconcile(transaction.getId());
            assertThat(reload(transaction).getStatus()).isEqualTo(PspTransactionStatus.SUCCESS);
            assertThat(outboxOf(transaction)).hasSize(1);
        } finally {
            BANK_STATUS.remove(transaction.getStan());
        }
    }

    private PspTransaction selectQr(PayingMerchant merchant) throws Exception {
        var initiated = initiate(merchant, "60.00", UUID.randomUUID());
        String token = tokenOf(initiated);
        mvc.perform(get("/api/v1/checkout/" + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.methods[0].code").value("QR"));
        mvc.perform(selectMethod(token, "QR")).andExpect(status().isOk())
                .andExpect(jsonPath("$.redirectUrl").value(startsWith("https://localhost:8445/pay/qr/")));
        return transactionRepository.findById(UUID.fromString(initiated.path("pspTransactionId").asString()))
                .orElseThrow();
    }
}
