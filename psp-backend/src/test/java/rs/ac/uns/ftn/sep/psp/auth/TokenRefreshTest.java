package rs.ac.uns.ftn.sep.psp.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

import org.junit.jupiter.api.Test;

import rs.ac.uns.ftn.sep.psp.domain.AuditOutcome;
import rs.ac.uns.ftn.sep.psp.domain.PspUser;
import rs.ac.uns.ftn.sep.psp.security.TokenScope;
import rs.ac.uns.ftn.sep.psp.service.AuditActions;
import rs.ac.uns.ftn.sep.psp.support.DashboardTest;
import tools.jackson.databind.JsonNode;

class TokenRefreshTest extends DashboardTest {

    @Test
    void refreshReturnsWorkingTokenWithoutRevokingOtherTabs() throws Exception {
        JsonNode merchant = createMerchantViaApi(superAdminToken());
        String username = merchant.get("adminUsername").asText();
        String original = fullTokenFor(username);
        int versionBefore = userRepository.findByUsername(username).orElseThrow().getTokenVersion();

        JsonNode refreshed = body(postAs("/api/v1/auth/refresh", original, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.expiresIn").value(900)));
        String newToken = refreshed.get("accessToken").asText();

        getAs("/api/v1/auth/me", newToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(username))
                .andExpect(jsonPath("$.idleTimeoutMinutes").value(15));
        // The token version is unchanged, so the original token (another tab) still works.
        getAs("/api/v1/auth/me", original).andExpect(status().isOk());
        assertThat(userRepository.findByUsername(username).orElseThrow().getTokenVersion()).isEqualTo(versionBefore);
        assertThat(auditCount(username, AuditActions.TOKEN_REFRESH, AuditOutcome.SUCCESS)).isZero();
    }

    @Test
    void refreshAfterLogoutIs401AndAudited() throws Exception {
        JsonNode merchant = createMerchantViaApi(superAdminToken());
        String token = fullTokenFor(merchant.get("adminUsername").asText());
        postAs("/api/v1/auth/logout", token, null).andExpect(status().isNoContent());
        long before = auditCount(null, AuditActions.TOKEN_REFRESH, AuditOutcome.FAILURE);
        postAs("/api/v1/auth/refresh", token, null).andExpect(status().isUnauthorized());
        assertThat(auditCount(null, AuditActions.TOKEN_REFRESH, AuditOutcome.FAILURE)).isEqualTo(before + 1);
    }

    @Test
    void stepTokensCannotRefresh() throws Exception {
        PspUser admin = userRepository.findByUsername("superadmin").orElseThrow();
        for (TokenScope scope : new TokenScope[] { TokenScope.PASSWORD_CHANGE, TokenScope.MFA_SETUP,
                TokenScope.MFA_PENDING }) {
            postAs("/api/v1/auth/refresh", jwtService.issue(admin, scope).token(), null)
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void userOfSuspendedMerchantCannotRefresh() throws Exception {
        String adminToken = superAdminToken();
        JsonNode merchant = createMerchantViaApi(adminToken);
        String token = fullTokenFor(merchant.get("adminUsername").asText());
        patchAs("/api/v1/admin/merchants/" + merchant.get("merchantId").asText() + "/status", adminToken,
                Map.of("status", "SUSPENDED")).andExpect(status().isOk());
        postAs("/api/v1/auth/refresh", token, null).andExpect(status().isUnauthorized());
        // A token issued after the suspension is refused by the refresh itself.
        postAs("/api/v1/auth/refresh", fullTokenFor(merchant.get("adminUsername").asText()), null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Nalog klijenta je suspendovan"));
    }
}
