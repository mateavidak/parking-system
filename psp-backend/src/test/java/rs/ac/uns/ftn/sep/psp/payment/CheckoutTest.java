package rs.ac.uns.ftn.sep.psp.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import okhttp3.mockwebserver.RecordedRequest;
import rs.ac.uns.ftn.sep.psp.domain.AuditOutcome;
import rs.ac.uns.ftn.sep.psp.domain.Merchant;
import rs.ac.uns.ftn.sep.psp.domain.MerchantStatus;
import rs.ac.uns.ftn.sep.psp.domain.PspTransaction;
import rs.ac.uns.ftn.sep.psp.domain.PspTransactionStatus;
import tools.jackson.databind.JsonNode;

class CheckoutTest extends PaymentIntegrationTest {

    @Test
    void checkoutShowsOnlyActiveMethods() throws Exception {
        PayingMerchant merchant = createPayingMerchant(Map.of("CARD", true, "QR", false, "PAYPAL", true));
        JsonNode initiated = initiate(merchant, "240.00", UUID.randomUUID());
        mvc.perform(MockMvcRequestBuilders.get("/api/v1/checkout/" + tokenOf(initiated)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amount").value(240.0))
                .andExpect(jsonPath("$.currency").value("RSD"))
                .andExpect(jsonPath("$.merchantName").isString())
                .andExpect(jsonPath("$.methods.length()").value(2))
                .andExpect(jsonPath("$.methods[0].code").value("PAYPAL"))
                .andExpect(jsonPath("$.methods[1].code").value("CARD"));
    }

    @Test
    void unknownTokenIs404() throws Exception {
        mvc.perform(MockMvcRequestBuilders.get("/api/v1/checkout/abc")).andExpect(status().isNotFound());
        mvc.perform(MockMvcRequestBuilders.get("/api/v1/checkout/" + "A".repeat(43))).andExpect(status().isNotFound());
    }

    @Test
    void expiredTokenIs410AndTransactionExpires() throws Exception {
        PayingMerchant merchant = createCardMerchant();
        JsonNode initiated = initiate(merchant, "240.00", UUID.randomUUID());
        PspTransaction transaction = transactionRepository
                .findById(UUID.fromString(initiated.get("pspTransactionId").asString())).orElseThrow();
        transaction.setExpiresAt(Instant.now().minusSeconds(1));
        transactionRepository.save(transaction);
        mvc.perform(MockMvcRequestBuilders.get("/api/v1/checkout/" + tokenOf(initiated))).andExpect(status().isGone());
        assertThat(reload(transaction).getStatus()).isEqualTo(PspTransactionStatus.EXPIRED);
        assertThat(outboxOf(transaction)).hasSize(1);
    }

    @Test
    void choosingCardSendsSignedTabela2RequestToBank() throws Exception {
        PayingMerchant merchant = createCardMerchant();
        JsonNode initiated = initiate(merchant, "240.00", UUID.randomUUID());
        int before = BANK_REQUESTS.size();
        String redirect = mvc.perform(selectMethod(tokenOf(initiated), "CARD"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.redirectUrl").value(org.hamcrest.Matchers.startsWith("https://localhost:8445/pay/")))
                .andReturn().getResponse().getContentAsString();

        RecordedRequest request = BANK_REQUESTS.get(before);
        String body = request.getBody().clone().readUtf8();
        assertThat(request.getPath()).isEqualTo("/api/v1/payment-requests");
        assertThat(request.getHeader("X-Bank-Merchant-Id")).isEqualTo(merchant.bankMerchantId());
        assertThat(request.getHeader("X-Signature"))
                .isEqualTo(hmacSigner.sign(merchant.bankKey(), request.getHeader("X-Timestamp") + "." + body));
        JsonNode sent = json.readTree(body);
        assertThat(sent.get("bankMerchantId").asString()).isEqualTo(merchant.bankMerchantId());
        assertThat(sent.get("type").asString()).isEqualTo("CARD");
        assertThat(sent.get("amount").decimalValue()).isEqualByComparingTo(new BigDecimal("240.00"));
        assertThat(sent.get("currency").asString()).isEqualTo("RSD");
        assertThat(sent.get("stan").asString()).matches("\\d{6}");
        assertThat(sent.get("pspTimestamp").asString()).matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}Z");

        PspTransaction transaction = transactionRepository
                .findById(UUID.fromString(initiated.get("pspTransactionId").asString())).orElseThrow();
        assertThat(transaction.getStatus()).isEqualTo(PspTransactionStatus.PENDING);
        assertThat(transaction.getStan()).isEqualTo(sent.get("stan").asString());
        assertThat(transaction.getPaymentMethodCode()).isEqualTo("CARD");
        assertThat(json.readTree(redirect).get("redirectUrl").asString()).endsWith(transaction.getProviderReference());
    }

    @Test
    void doubleChoiceReturnsSameRedirectWithoutSecondBankRequest() throws Exception {
        PayingMerchant merchant = createCardMerchant();
        JsonNode initiated = initiate(merchant, "240.00", UUID.randomUUID());
        String first = mvc.perform(selectMethod(tokenOf(initiated), "CARD")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        int bankRequests = BANK_REQUESTS.size();
        String second = mvc.perform(selectMethod(tokenOf(initiated), "CARD")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(second).isEqualTo(first);
        assertThat(BANK_REQUESTS).hasSize(bankRequests);
    }

    @Test
    void methodWithoutPluginIs501AndInactiveMethodIs400() throws Exception {
        PayingMerchant merchant = createPayingMerchant(Map.of("CARD", true, "PAYPAL", true, "QR", false));
        JsonNode initiated = initiate(merchant, "240.00", UUID.randomUUID());
        mvc.perform(selectMethod(tokenOf(initiated), "PAYPAL")).andExpect(status().isNotImplemented());
        mvc.perform(selectMethod(tokenOf(initiated), "QR")).andExpect(status().isBadRequest());
        mvc.perform(selectMethod(tokenOf(initiated), "CRYPTO")).andExpect(status().isBadRequest());
        assertThat(transactionRepository.findById(UUID.fromString(initiated.get("pspTransactionId").asString()))
                .orElseThrow().getStatus()).isEqualTo(PspTransactionStatus.CREATED);
    }

    @Test
    void otherMethodAfterStartIsRejected() throws Exception {
        PayingMerchant merchant = createPayingMerchant(Map.of("CARD", true, "PAYPAL", true));
        JsonNode initiated = initiate(merchant, "240.00", UUID.randomUUID());
        mvc.perform(selectMethod(tokenOf(initiated), "CARD")).andExpect(status().isOk());
        mvc.perform(selectMethod(tokenOf(initiated), "PAYPAL")).andExpect(status().isConflict());
    }

    @Test
    void bankDownGives503AndCustomerCanRetry() throws Exception {
        PayingMerchant merchant = createCardMerchant();
        JsonNode initiated = initiate(merchant, "240.00", UUID.randomUUID());
        UUID id = UUID.fromString(initiated.get("pspTransactionId").asString());
        bankDown = true;
        try {
            mvc.perform(selectMethod(tokenOf(initiated), "CARD"))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.detail").value("Banka trenutno nije dostupna, pokušajte ponovo"));
        } finally {
            bankDown = false;
        }
        assertThat(transactionRepository.findById(id).orElseThrow().getStatus()).isEqualTo(PspTransactionStatus.CREATED);
        mvc.perform(selectMethod(tokenOf(initiated), "CARD")).andExpect(status().isOk());
        assertThat(transactionRepository.findById(id).orElseThrow().getStatus()).isEqualTo(PspTransactionStatus.PENDING);
    }

    @Test
    void unsupportedCurrencyGives422AndTransactionStaysCreated() throws Exception {
        PayingMerchant merchant = createCardMerchant();
        MvcResult initiatedResult = mvc.perform(signed("POST", "/api/v1/payments", merchant.api(),
                initiateBody("10.00", "GBP", UUID.randomUUID()))).andExpect(status().isCreated()).andReturn();
        JsonNode initiated = json.readTree(initiatedResult.getResponse().getContentAsString());
        UUID id = UUID.fromString(initiated.get("pspTransactionId").asString());
        bankError = new BankError(422, "{\"type\":\"about:blank\",\"title\":\"Unprocessable Content\",\"status\":422,"
                + "\"detail\":\"Nepodržana valuta\",\"code\":\"UNSUPPORTED_CURRENCY\"}");
        try {
            mvc.perform(selectMethod(tokenOf(initiated), "CARD"))
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.detail").value("Izabrani način plaćanja nije podržan za valutu GBP."));
        } finally {
            bankError = null;
        }
        assertThat(transactionRepository.findById(id).orElseThrow().getStatus()).isEqualTo(PspTransactionStatus.CREATED);
        assertThat(auditLogRepository.findAll()).anyMatch(a -> id.toString().equals(a.getEntityId())
                && a.getOutcome() == AuditOutcome.FAILURE && a.getDetails() != null
                && a.getDetails().contains("valutu GBP"));
    }

    @Test
    void otherBankClientErrorGives502AndTransactionStaysCreated() throws Exception {
        PayingMerchant merchant = createCardMerchant();
        JsonNode initiated = initiate(merchant, "240.00", UUID.randomUUID());
        UUID id = UUID.fromString(initiated.get("pspTransactionId").asString());
        bankError = new BankError(400, "{\"status\":400,\"detail\":\"STAN mora imati tačno 6 cifara\"}");
        try {
            mvc.perform(selectMethod(tokenOf(initiated), "CARD"))
                    .andExpect(status().isBadGateway())
                    .andExpect(jsonPath("$.detail").value("Banka je odbila zahtev za plaćanje."));
        } finally {
            bankError = null;
        }
        assertThat(transactionRepository.findById(id).orElseThrow().getStatus()).isEqualTo(PspTransactionStatus.CREATED);
        mvc.perform(selectMethod(tokenOf(initiated), "CARD")).andExpect(status().isOk());
    }

    @Test
    void bankReturnRedirectsByStatusWithoutStatusInUrl() throws Exception {
        PayingMerchant merchant = createCardMerchant();
        PspTransaction success = pendingCardPayment(merchant);
        mvc.perform(bankCallback(merchant, success, "RESERVED", merchant.bankKey())).andExpect(status().isOk());
        mvc.perform(MockMvcRequestBuilders.get("/api/v1/checkout/bank-return")
                        .param("paymentId", success.getProviderReference()))
                .andExpect(status().isSeeOther())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("Location",
                        "https://localhost:4201/payment/success?merchantOrderId=" + success.getMerchantOrderId()));

        PspTransaction failed = pendingCardPayment(merchant);
        mvc.perform(bankCallback(merchant, failed, "DECLINED", merchant.bankKey())).andExpect(status().isOk());
        mvc.perform(MockMvcRequestBuilders.get("/api/v1/checkout/bank-return")
                        .param("paymentId", failed.getProviderReference()))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("Location",
                        "https://localhost:4201/payment/failed?merchantOrderId=" + failed.getMerchantOrderId()));

        // No callback and the bank still says CREATED -> error page, transaction stays PENDING.
        PspTransaction pending = pendingCardPayment(merchant);
        mvc.perform(MockMvcRequestBuilders.get("/api/v1/checkout/bank-return")
                        .param("paymentId", pending.getProviderReference()))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("Location",
                        "https://localhost:4201/payment/error?merchantOrderId=" + pending.getMerchantOrderId()));
        assertThat(reload(pending).getStatus()).isEqualTo(PspTransactionStatus.PENDING);

        mvc.perform(MockMvcRequestBuilders.get("/api/v1/checkout/bank-return").param("paymentId", "nepoznat"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("Location",
                        "https://localhost:4202/pay/error"));
    }

    @Test
    void suspendedMerchantLinkIs403UntilReactivation() throws Exception {
        PayingMerchant merchant = createCardMerchant();
        JsonNode initiated = initiate(merchant, "240.00", UUID.randomUUID());
        UUID id = UUID.fromString(initiated.get("pspTransactionId").asString());
        JsonNode started = initiate(merchant, "240.00", UUID.randomUUID());
        mvc.perform(selectMethod(tokenOf(started), "CARD")).andExpect(status().isOk());
        UUID startedId = UUID.fromString(started.get("pspTransactionId").asString());

        setMerchantStatus(merchant, MerchantStatus.SUSPENDED);
        int bankRequests = BANK_REQUESTS.size();
        for (JsonNode link : List.of(initiated, started)) {
            mvc.perform(MockMvcRequestBuilders.get("/api/v1/checkout/" + tokenOf(link)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("MERCHANT_SUSPENDED"))
                    .andExpect(jsonPath("$.detail").value("Prodavac trenutno ne prima plaćanja."));
            mvc.perform(selectMethod(tokenOf(link), "CARD"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("MERCHANT_SUSPENDED"));
        }
        assertThat(BANK_REQUESTS).hasSize(bankRequests);
        assertThat(transactionRepository.findById(id).orElseThrow().getStatus()).isEqualTo(PspTransactionStatus.CREATED);
        assertThat(transactionRepository.findById(startedId).orElseThrow().getStatus())
                .isEqualTo(PspTransactionStatus.PENDING);

        setMerchantStatus(merchant, MerchantStatus.ACTIVE);
        mvc.perform(MockMvcRequestBuilders.get("/api/v1/checkout/" + tokenOf(initiated))).andExpect(status().isOk());
        mvc.perform(selectMethod(tokenOf(initiated), "CARD")).andExpect(status().isOk());
    }

    @Test
    void startedPaymentOfSuspendedMerchantIsStillCompleted() throws Exception {
        PayingMerchant merchant = createCardMerchant();
        PspTransaction transaction = pendingCardPayment(merchant);
        setMerchantStatus(merchant, MerchantStatus.SUSPENDED);

        mvc.perform(bankCallback(merchant, transaction, "RESERVED", merchant.bankKey())).andExpect(status().isOk());
        assertThat(reload(transaction).getStatus()).isEqualTo(PspTransactionStatus.SUCCESS);
        assertThat(outboxOf(transaction)).hasSize(1);
        mvc.perform(MockMvcRequestBuilders.get("/api/v1/checkout/bank-return")
                        .param("paymentId", transaction.getProviderReference()))
                .andExpect(status().isSeeOther())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("Location",
                        "https://localhost:4201/payment/success?merchantOrderId=" + transaction.getMerchantOrderId()));
    }

    private void setMerchantStatus(PayingMerchant merchant, MerchantStatus newStatus) {
        Merchant entity = merchantRepository.findById(merchant.api().id()).orElseThrow();
        entity.setStatus(newStatus);
        merchantRepository.save(entity);
    }

    @Test
    void finishedPaymentLinkIs409() throws Exception {
        PayingMerchant merchant = createCardMerchant();
        JsonNode initiated = initiate(merchant, "240.00", UUID.randomUUID());
        mvc.perform(selectMethod(tokenOf(initiated), "CARD")).andExpect(status().isOk());
        PspTransaction transaction = transactionRepository
                .findById(UUID.fromString(initiated.get("pspTransactionId").asString())).orElseThrow();
        mvc.perform(bankCallback(merchant, transaction, "RESERVED", merchant.bankKey())).andExpect(status().isOk());
        mvc.perform(MockMvcRequestBuilders.get("/api/v1/checkout/" + tokenOf(initiated))).andExpect(status().isConflict());
    }
}
