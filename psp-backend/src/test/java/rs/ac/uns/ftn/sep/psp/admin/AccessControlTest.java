package rs.ac.uns.ftn.sep.psp.admin;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

import org.junit.jupiter.api.Test;

import rs.ac.uns.ftn.sep.psp.domain.PspUser;
import rs.ac.uns.ftn.sep.psp.security.TokenScope;
import rs.ac.uns.ftn.sep.psp.support.DashboardTest;
import tools.jackson.databind.JsonNode;

class AccessControlTest extends DashboardTest {

    @Test
    void merchantAdminCannotUseAdminApi() throws Exception {
        JsonNode merchant = createMerchantViaApi(superAdminToken());
        String merchantToken = fullTokenFor(merchant.get("adminUsername").asText());
        getAs("/api/v1/admin/merchants", merchantToken)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Nemate pravo pristupa"));
        postAs("/api/v1/admin/payment-methods", merchantToken,
                Map.of("code", "EVIL", "name", "x", "baseUrl", "https://evil.test")).andExpect(status().isForbidden());
    }

    @Test
    void superAdminCannotUseMerchantApi() throws Exception {
        getAs("/api/v1/merchant/settings", superAdminToken()).andExpect(status().isForbidden());
    }

    @Test
    void missingOrInvalidTokenIs401() throws Exception {
        getAs("/api/v1/admin/merchants", null).andExpect(status().isUnauthorized());
        getAs("/api/v1/merchant/settings", null).andExpect(status().isUnauthorized());
        getAs("/api/v1/auth/me", null).andExpect(status().isUnauthorized());
        getAs("/api/v1/admin/merchants", "not-a-jwt").andExpect(status().isUnauthorized());
        getAs("/api/v1/something-else", null).andExpect(status().isUnauthorized());
    }

    @Test
    void stepTokenCannotUseDashboard() throws Exception {
        PspUser admin = userRepository.findByUsername("superadmin").orElseThrow();
        String stepToken = jwtService.issue(admin, TokenScope.PASSWORD_CHANGE).token();
        getAs("/api/v1/admin/merchants", stepToken).andExpect(status().isForbidden());
    }

    @Test
    void staleTokenDoesNotBlockLogin() throws Exception {
        postAs("/api/v1/auth/login", "stale-token", Map.of("username", "nobody", "password", "x"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Pogrešno korisničko ime ili lozinka"));
    }

    @Test
    void merchantSeesOnlyItsOwnData() throws Exception {
        String adminToken = superAdminToken();
        JsonNode a = createMerchantViaApi(adminToken);
        JsonNode b = createMerchantViaApi(adminToken);
        String tokenA = fullTokenFor(a.get("adminUsername").asText());
        String tokenB = fullTokenFor(b.get("adminUsername").asText());

        putAs("/api/v1/merchant/settings", tokenA, urls()).andExpect(status().isOk());
        getAs("/api/v1/merchant/settings", tokenB)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.merchantCode").value(b.get("merchantCode").asText()))
                .andExpect(jsonPath("$.successUrl").isEmpty());
        getAs("/api/v1/merchant/settings", tokenA)
                .andExpect(jsonPath("$.merchantCode").value(a.get("merchantCode").asText()))
                .andExpect(jsonPath("$.successUrl").value("https://shop.test/success"));
    }

    @Test
    void healthIsPublic() throws Exception {
        getAs("/actuator/health", null).andExpect(status().isOk());
    }
}
