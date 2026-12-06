package rs.ac.uns.ftn.sep.psp.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import rs.ac.uns.ftn.sep.psp.domain.PspTransaction;
import tools.jackson.databind.JsonNode;

/** Spec 6b: status query by GLOBAL_TRANSACTION_ID (same response as by merchantOrderId). */
class PaymentStatusByGlobalTransactionTest extends PaymentIntegrationTest {

    private static final String BY_GTID = "/api/v1/payments/by-global-transaction/%s/status";

    @Test
    void ownTransactionByGtidReturnsSameDataAsByMerchantOrderId() throws Exception {
        PayingMerchant merchant = createCardMerchant();
        PspTransaction transaction = paidTransaction(merchant);
        String gtid = transaction.getGlobalTransactionId();
        assertThat(gtid).isNotBlank();

        String byOrder = mvc.perform(signed("GET", "/api/v1/payments/" + transaction.getMerchantOrderId() + "/status",
                        merchant.api(), ""))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String byGtid = mvc.perform(signed("GET", BY_GTID.formatted(gtid), merchant.api(), ""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.globalTransactionId").value(gtid))
                .andExpect(jsonPath("$.status").value("SUCCESS"))
                .andReturn().getResponse().getContentAsString();

        JsonNode fromOrder = json.readTree(byOrder);
        JsonNode fromGtid = json.readTree(byGtid);
        assertThat(fromGtid).isEqualTo(fromOrder);
        assertThat(fromGtid.get("merchantOrderId").asString()).isEqualTo(transaction.getMerchantOrderId().toString());
    }

    @Test
    void otherMerchantsTransactionGives404() throws Exception {
        PspTransaction transaction = paidTransaction(createCardMerchant());
        PayingMerchant other = createCardMerchant();
        mvc.perform(signed("GET", BY_GTID.formatted(transaction.getGlobalTransactionId()), other.api(), ""))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Transakcija nije pronađena"));
    }

    @Test
    void unknownGtidGives404WithSameMessage() throws Exception {
        PayingMerchant merchant = createCardMerchant();
        mvc.perform(signed("GET", BY_GTID.formatted(UUID.randomUUID()), merchant.api(), ""))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Transakcija nije pronađena"));
    }

    @Test
    void requestWithoutSignatureGives401() throws Exception {
        PayingMerchant merchant = createCardMerchant();
        PspTransaction transaction = paidTransaction(merchant);
        mvc.perform(MockMvcRequestBuilders.get(BY_GTID.formatted(transaction.getGlobalTransactionId()))
                        .header("X-Merchant-Id", merchant.api().merchantCode())
                        .header("X-Api-Key", merchant.api().apiKey()))
                .andExpect(status().isUnauthorized());
    }

    /** CARD payment confirmed by a signed RESERVED callback (SUCCESS, with a GLOBAL_TRANSACTION_ID). */
    private PspTransaction paidTransaction(PayingMerchant merchant) throws Exception {
        PspTransaction transaction = pendingCardPayment(merchant);
        mvc.perform(bankCallback(merchant, transaction, "RESERVED", merchant.bankKey())).andExpect(status().isOk());
        return reload(transaction);
    }
}
