package rs.ac.uns.ftn.sep.psp.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import rs.ac.uns.ftn.sep.psp.domain.Merchant;
import rs.ac.uns.ftn.sep.psp.domain.PspUser;
import rs.ac.uns.ftn.sep.psp.support.DashboardTest;
import tools.jackson.databind.JsonNode;

class AdminMerchantTest extends DashboardTest {

    @Test
    void createMerchantReturnsSecretsOnceAndStoresOnlyHashes() throws Exception {
        JsonNode created = createMerchantViaApi(superAdminToken());
        String apiKey = created.get("apiKey").asText();
        String sharedSecret = created.get("sharedSecret").asText();
        String temporaryPassword = created.get("temporaryPassword").asText();

        assertThat(created.get("merchantCode").asText()).matches("^M-[A-Z0-9]{8}$");
        assertThat(apiKey).startsWith("pk_");
        assertThat(temporaryPassword).hasSize(16);

        Merchant merchant = merchantRepository.findById(UUID.fromString(created.get("merchantId").asText()))
                .orElseThrow();
        assertThat(merchant.getApiKeyHash()).isNotEqualTo(apiKey).doesNotContain(apiKey).hasSize(64);
        assertThat(merchant.getWebhookSecretEncrypted()).startsWith("v1:").doesNotContain(sharedSecret);
        assertThat(secretCipher.decrypt(merchant.getWebhookSecretEncrypted())).isEqualTo(sharedSecret);
        assertThat(merchant.getSuccessUrl()).isNull();
        PspUser admin = userRepository.findByUsername(created.get("adminUsername").asText()).orElseThrow();
        assertThat(admin.isMustChangePassword()).isTrue();
        assertThat(admin.getPasswordHash()).startsWith("$2").doesNotContain(temporaryPassword);

        postAs("/api/v1/auth/login", null, Map.of("username", admin.getUsername(), "password", temporaryPassword))
                .andExpect(jsonPath("$.step").value("PASSWORD_CHANGE"));
    }

    @Test
    void duplicatesAreRejected() throws Exception {
        String token = superAdminToken();
        JsonNode created = createMerchantViaApi(token);
        String name = merchantRepository.findById(UUID.fromString(created.get("merchantId").asText()))
                .orElseThrow().getName();
        String username = created.get("adminUsername").asText();
        postAs("/api/v1/admin/merchants", token,
                Map.of("name", name, "adminUsername", unique("u"), "adminEmail", unique("e") + "@x.test"))
                .andExpect(status().isConflict());
        postAs("/api/v1/admin/merchants", token,
                Map.of("name", unique("Shop"), "adminUsername", username, "adminEmail", unique("e") + "@x.test"))
                .andExpect(status().isConflict());
        postAs("/api/v1/admin/merchants", token,
                Map.of("name", unique("Shop"), "adminUsername", unique("u"), "adminEmail", username + "@shop.test"))
                .andExpect(status().isConflict());
    }

    @Test
    void invalidInputIs400WithFieldList() throws Exception {
        postAs("/api/v1/admin/merchants", superAdminToken(),
                Map.of("name", "", "adminUsername", "a b", "adminEmail", "not-an-email"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(3));
    }

    @Test
    void listShowsMerchantsWithAdmin() throws Exception {
        String token = superAdminToken();
        JsonNode created = createMerchantViaApi(token);
        getAs("/api/v1/admin/merchants", token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.merchantCode == '" + created.get("merchantCode").asText()
                        + "')].adminUsername").value(created.get("adminUsername").asText()))
                .andExpect(jsonPath("$[?(@.merchantCode == 'PARKING')].adminUsername").value("parking-admin"));
    }

    @Test
    void suspendRevokesMerchantTokensAndResetPasswordWorks() throws Exception {
        String token = superAdminToken();
        JsonNode created = createMerchantViaApi(token);
        String id = created.get("merchantId").asText();
        String merchantToken = fullTokenFor(created.get("adminUsername").asText());
        getAs("/api/v1/merchant/settings", merchantToken).andExpect(status().isOk());

        patchAs("/api/v1/admin/merchants/" + id + "/status", token, Map.of("status", "SUSPENDED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUSPENDED"));
        getAs("/api/v1/merchant/settings", merchantToken).andExpect(status().isUnauthorized());
        patchAs("/api/v1/admin/merchants/" + id + "/status", token, Map.of("status", "ACTIVE"))
                .andExpect(status().isOk());

        JsonNode reset = body(postAs("/api/v1/admin/merchants/" + id + "/admin/reset-password", token, null)
                .andExpect(status().isOk()));
        String newPassword = reset.get("temporaryPassword").asText();
        assertThat(newPassword).isNotEqualTo(created.get("temporaryPassword").asText());
        postAs("/api/v1/auth/login", null, Map.of("username", created.get("adminUsername").asText(),
                "password", newPassword))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.step").value("PASSWORD_CHANGE"));
    }

    @Test
    void unknownMerchantIs404() throws Exception {
        patchAs("/api/v1/admin/merchants/" + UUID.randomUUID() + "/status", superAdminToken(),
                Map.of("status", "SUSPENDED")).andExpect(status().isNotFound());
    }
}
