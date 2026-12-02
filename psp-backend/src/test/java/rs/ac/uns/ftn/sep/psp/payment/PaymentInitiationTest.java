package rs.ac.uns.ftn.sep.psp.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import rs.ac.uns.ftn.sep.psp.domain.MerchantStatus;
import rs.ac.uns.ftn.sep.psp.domain.PspTransaction;
import rs.ac.uns.ftn.sep.psp.domain.PspTransactionStatus;
import tools.jackson.databind.JsonNode;

class PaymentInitiationTest extends PaymentIntegrationTest {

    @Test
    void initiationCreatesTransactionAndOneTimeLink() throws Exception {
        PayingMerchant merchant = createCardMerchant();
        UUID orderId = UUID.randomUUID();
        mvc.perform(signed("POST", "/api/v1/payments", merchant.api(), initiateBody("240.00", "RSD", orderId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.pspTransactionId").isString())
                .andExpect(jsonPath("$.paymentUrl").value(org.hamcrest.Matchers.matchesPattern(
                        "https://localhost:4202/pay/[A-Za-z0-9_-]{43}")))
                .andExpect(jsonPath("$.expiresAt").isString());
        PspTransaction transaction = transactionRepository
                .findByMerchantIdAndMerchantOrderId(merchant.api().id(), orderId).orElseThrow();
        assertThat(transaction.getStatus()).isEqualTo(PspTransactionStatus.CREATED);
        assertThat(transaction.getPaymentTokenHash()).hasSize(64);
    }

    @Test
    void repeatedOrderWithSameAmountRenewsTokenAndDifferentAmountIsRejected() throws Exception {
        PayingMerchant merchant = createCardMerchant();
        UUID orderId = UUID.randomUUID();
        JsonNode first = initiate(merchant, "240.00", orderId);
        String second = mvc.perform(signed("POST", "/api/v1/payments", merchant.api(),
                        initiateBody("240.00", "RSD", orderId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pspTransactionId").value(first.get("pspTransactionId").asString()))
                .andReturn().getResponse().getContentAsString();
        String newToken = tokenOf(json.readTree(second));
        assertThat(newToken).isNotEqualTo(tokenOf(first));
        mvc.perform(MockMvcRequestBuilders.get("/api/v1/checkout/" + tokenOf(first))).andExpect(status().isNotFound());
        mvc.perform(MockMvcRequestBuilders.get("/api/v1/checkout/" + newToken)).andExpect(status().isOk());

        mvc.perform(signed("POST", "/api/v1/payments", merchant.api(), initiateBody("1.00", "RSD", orderId)))
                .andExpect(status().isConflict());
        mvc.perform(signed("POST", "/api/v1/payments", merchant.api(), initiateBody("240.00", "EUR", orderId)))
                .andExpect(status().isConflict());
    }

    @Test
    void wrongSignatureIsRejected() throws Exception {
        PayingMerchant merchant = createCardMerchant();
        TestMerchant wrong = new TestMerchant(merchant.api().id(), merchant.api().merchantCode(),
                merchant.api().apiKey(), "pogresna-tajna");
        mvc.perform(signed("POST", "/api/v1/payments", wrong, initiateBody("240.00", "RSD", UUID.randomUUID())))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void merchantWithoutUrlsCannotInitiate() throws Exception {
        TestMerchant merchant = createMerchant(MerchantStatus.ACTIVE);
        mvc.perform(signed("POST", "/api/v1/payments", merchant, initiateBody("240.00", "RSD", UUID.randomUUID())))
                .andExpect(status().isConflict());
    }

    @Test
    void invalidRequestDataIsRejected() throws Exception {
        PayingMerchant merchant = createCardMerchant();
        mvc.perform(signed("POST", "/api/v1/payments", merchant.api(), initiateBody("10.123", "RSD", UUID.randomUUID())))
                .andExpect(status().isBadRequest());
        mvc.perform(signed("POST", "/api/v1/payments", merchant.api(), initiateBody("-1", "RSD", UUID.randomUUID())))
                .andExpect(status().isBadRequest());
        mvc.perform(signed("POST", "/api/v1/payments", merchant.api(), initiateBody("10.00", "XYZ", UUID.randomUUID())))
                .andExpect(status().isBadRequest());
        mvc.perform(signed("POST", "/api/v1/payments", merchant.api(),
                        "{\"amount\":10.00,\"currency\":\"RSD\",\"merchantOrderId\":\"nije-uuid\",\"merchantTimestamp\":\"2026-12-01T12:00:00Z\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void statusQueryReturnsOwnTransactionOnly() throws Exception {
        PayingMerchant merchant = createCardMerchant();
        PayingMerchant other = createCardMerchant();
        UUID orderId = UUID.randomUUID();
        initiate(merchant, "99.50", orderId);
        mvc.perform(signed("GET", "/api/v1/payments/" + orderId + "/status", merchant.api(), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CREATED"))
                .andExpect(jsonPath("$.amount").value(99.5))
                .andExpect(jsonPath("$.currency").value("RSD"))
                .andExpect(jsonPath("$.merchantOrderId").value(orderId.toString()));
        mvc.perform(signed("GET", "/api/v1/payments/" + orderId + "/status", other.api(), null))
                .andExpect(status().isNotFound());
    }
}
