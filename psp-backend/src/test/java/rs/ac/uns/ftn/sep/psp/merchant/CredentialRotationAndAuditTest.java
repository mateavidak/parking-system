package rs.ac.uns.ftn.sep.psp.merchant;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.UUID;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;

import rs.ac.uns.ftn.sep.psp.support.DashboardTest;
import tools.jackson.databind.JsonNode;

class CredentialRotationAndAuditTest extends DashboardTest {

    @Test
    void rotatedCredentialsReplaceOldOnesImmediately() throws Exception {
        JsonNode created = createMerchantViaApi(superAdminToken());
        UUID merchantId = UUID.fromString(created.get("merchantId").asText());
        String code = created.get("merchantCode").asText();
        TestMerchant old = new TestMerchant(merchantId, code, created.get("apiKey").asText(),
                created.get("sharedSecret").asText());
        mvc.perform(signed("GET", "/api/v1/payments/test", old, null)).andExpect(status().isOk());

        String token = fullTokenFor(created.get("adminUsername").asText());
        JsonNode rotated = body(postAs("/api/v1/merchant/credentials/rotate", token, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.merchantCode").value(code)));
        TestMerchant fresh = new TestMerchant(merchantId, code, rotated.get("apiKey").asText(),
                rotated.get("sharedSecret").asText());

        mvc.perform(signed("GET", "/api/v1/payments/test", old, null)).andExpect(status().isUnauthorized());
        mvc.perform(signed("GET", "/api/v1/payments/test", fresh, null)).andExpect(status().isOk());
    }

    @Test
    void auditLogRecordsLoginsMerchantRegistrationAndMethodChanges() throws Exception {
        String adminToken = superAdminToken();
        JsonNode created = createMerchantViaApi(adminToken);
        String username = created.get("adminUsername").asText();
        postAs("/api/v1/auth/login", null, Map.of("username", username, "password", "Wrong#Password1"))
                .andExpect(status().isUnauthorized());
        postAs("/api/v1/auth/login", null,
                Map.of("username", username, "password", created.get("temporaryPassword").asText()))
                .andExpect(status().isOk());
        String token = fullTokenFor(username);
        putAs("/api/v1/merchant/settings", token, urls()).andExpect(status().isOk());
        putAs("/api/v1/merchant/payment-methods/CARD", token, Map.of("active", true, "config", cardConfig()))
                .andExpect(status().isOk());
        putAs("/api/v1/merchant/payment-methods/CARD", token, Map.of("active", false))
                .andExpect(status().isConflict());

        getAs("/api/v1/admin/audit-logs?actor=" + username + "&action=LOGIN&outcome=FAILURE", adminToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].correlationId").isNotEmpty());
        getAs("/api/v1/admin/audit-logs?actor=" + username + "&action=LOGIN&outcome=SUCCESS", adminToken)
                .andExpect(jsonPath("$.totalElements").value(1));
        getAs("/api/v1/admin/audit-logs?action=MERCHANT_REGISTERED&outcome=SUCCESS&size=100", adminToken)
                .andExpect(jsonPath("$.content[*].entityId").value(Matchers.hasItem(created.get("merchantId").asText())));
        getAs("/api/v1/admin/audit-logs?actor=" + username + "&action=PAYMENT_METHOD_UPDATE", adminToken)
                .andExpect(jsonPath("$.totalElements").value(1));
        getAs("/api/v1/admin/audit-logs?actor=" + username + "&action=PAYMENT_METHOD_DEACTIVATE", adminToken)
                .andExpect(jsonPath("$.content[0].outcome").value("FAILURE"));

        // Newest first, default page size 20, max 100.
        getAs("/api/v1/admin/audit-logs", adminToken)
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.page").value(0));
        getAs("/api/v1/admin/audit-logs?size=101", adminToken).andExpect(status().isBadRequest());
    }

    @Test
    void auditDetailsNeverContainSecrets() throws Exception {
        JsonNode created = createMerchantViaApi(superAdminToken());
        String apiKey = created.get("apiKey").asText();
        String secret = created.get("sharedSecret").asText();
        String password = created.get("temporaryPassword").asText();
        auditLogRepository.findAll().forEach(entry -> {
            String text = String.valueOf(entry.getDetails()) + entry.getActor() + entry.getEntityId();
            org.assertj.core.api.Assertions.assertThat(text)
                    .doesNotContain(apiKey).doesNotContain(secret).doesNotContain(password);
        });
    }
}
