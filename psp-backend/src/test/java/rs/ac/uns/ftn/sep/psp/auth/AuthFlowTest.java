package rs.ac.uns.ftn.sep.psp.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import rs.ac.uns.ftn.sep.psp.domain.AuditOutcome;
import rs.ac.uns.ftn.sep.psp.domain.PspUser;
import rs.ac.uns.ftn.sep.psp.domain.UserRole;
import rs.ac.uns.ftn.sep.psp.service.AuditActions;
import rs.ac.uns.ftn.sep.psp.support.DashboardTest;
import tools.jackson.databind.JsonNode;

class AuthFlowTest extends DashboardTest {

    private static final String TEST_TOTP_SECRET = "JBSWY3DPEHPK3PXPJBSWY3DPEHPK3PXP";

    @Test
    void firstLoginPasswordChangeMfaSetupMeAndLogout() throws Exception {
        JsonNode merchant = createMerchantViaApi(superAdminToken());
        String username = merchant.get("adminUsername").asText();
        String temporaryPassword = merchant.get("temporaryPassword").asText();

        // 1. Login with the temporary password requires a password change.
        JsonNode login = body(postAs("/api/v1/auth/login", null,
                Map.of("username", username, "password", temporaryPassword))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.step").value("PASSWORD_CHANGE")));
        String passwordToken = login.get("token").asText();

        // A step token does not grant access to the dashboard.
        getAs("/api/v1/auth/me", passwordToken).andExpect(status().isForbidden());
        getAs("/api/v1/merchant/settings", passwordToken).andExpect(status().isForbidden());

        // 2. Password rules: 11 characters and reuse of the current password are rejected.
        postAs("/api/v1/auth/password", passwordToken,
                Map.of("currentPassword", temporaryPassword, "newPassword", "Kratka#123x"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].message").value("Lozinka mora imati najmanje 12 karaktera"));
        postAs("/api/v1/auth/password", passwordToken,
                Map.of("currentPassword", temporaryPassword, "newPassword", temporaryPassword))
                .andExpect(status().isBadRequest());

        JsonNode changed = body(postAs("/api/v1/auth/password", passwordToken,
                Map.of("currentPassword", temporaryPassword, "newPassword", STRONG_PASSWORD))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.step").value("MFA_SETUP")));
        String setupToken = changed.get("token").asText();
        // The old step token is revoked by the new token version.
        postAs("/api/v1/auth/password", passwordToken,
                Map.of("currentPassword", STRONG_PASSWORD, "newPassword", "Druga#Lozinka2026"))
                .andExpect(status().isUnauthorized());

        // 3. MFA setup returns the otpauth URI, QR code and secret; the secret is stored encrypted.
        JsonNode setup = body(postAs("/api/v1/auth/mfa/setup", setupToken, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.qrCodeDataUri").value(startsWith("data:image/png;base64,"))));
        String secret = setup.get("secretForManualEntry").asText();
        assertThat(setup.get("otpauthUri").asText()).startsWith("otpauth://totp/").contains("issuer=SEP");
        PspUser stored = userRepository.findByUsername(username).orElseThrow();
        assertThat(stored.getMfaSecretEncrypted()).startsWith("v1:").doesNotContain(secret);
        assertThat(stored.isMfaEnabled()).isFalse();

        // 4. Wrong code → 401, correct code → DONE with a FULL token.
        postAs("/api/v1/auth/mfa/confirm", setupToken, Map.of("code", wrongCode(secret)))
                .andExpect(status().isUnauthorized());
        String usedCode = currentCode(secret);
        JsonNode done = body(postAs("/api/v1/auth/mfa/confirm", setupToken, Map.of("code", usedCode))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.step").value("DONE"))
                .andExpect(jsonPath("$.role").value("MERCHANT_ADMIN"))
                .andExpect(jsonPath("$.merchantId").value(merchant.get("merchantId").asText()))
                .andExpect(jsonPath("$.expiresIn").value(900)));
        String accessToken = done.get("accessToken").asText();
        Long usedStep = userRepository.findByUsername(username).orElseThrow().getMfaLastUsedStep();
        assertThat(usedStep).isNotNull();
        String laterCode = totpService.codeForStep(secret, usedStep + 1);

        // 5. /me
        getAs("/api/v1/auth/me", accessToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(username))
                .andExpect(jsonPath("$.merchantCode").value(merchant.get("merchantCode").asText()));

        // 6. Logout revokes every existing token.
        postAs("/api/v1/auth/logout", accessToken, null).andExpect(status().isNoContent());
        getAs("/api/v1/auth/me", accessToken).andExpect(status().isUnauthorized());

        // 7. Next login: MFA_VERIFY; the code that was already used is rejected, the next one works.
        JsonNode second = body(postAs("/api/v1/auth/login", null,
                Map.of("username", username, "password", STRONG_PASSWORD))
                .andExpect(jsonPath("$.step").value("MFA_VERIFY")));
        String pendingToken = second.get("token").asText();
        postAs("/api/v1/auth/mfa/verify", pendingToken, Map.of("code", usedCode))
                .andExpect(status().isUnauthorized());
        postAs("/api/v1/auth/mfa/verify", pendingToken, Map.of("code", laterCode))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.step").value("DONE"));
        // The same code cannot be used a second time.
        JsonNode third = body(postAs("/api/v1/auth/login", null,
                Map.of("username", username, "password", STRONG_PASSWORD)));
        postAs("/api/v1/auth/mfa/verify", third.get("token").asText(), Map.of("code", laterCode))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void unknownUserAndWrongPasswordGetTheSameMessage() throws Exception {
        String message = "Pogrešno korisničko ime ili lozinka";
        postAs("/api/v1/auth/login", null, Map.of("username", "nobody-" + UUID.randomUUID(), "password", "x"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value(message));
        PspUser user = mfaUser("wrong-pass");
        postAs("/api/v1/auth/login", null, Map.of("username", user.getUsername(), "password", "Wrong#Password1"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value(message));
    }

    @Test
    void fiveWrongPasswordsLockTheAccount() throws Exception {
        PspUser user = mfaUser("lock");
        for (int i = 0; i < 5; i++) {
            postAs("/api/v1/auth/login", null, Map.of("username", user.getUsername(), "password", "Wrong#Password1"))
                    .andExpect(status().isUnauthorized());
        }
        postAs("/api/v1/auth/login", null, Map.of("username", user.getUsername(), "password", STRONG_PASSWORD))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Nalog je privremeno zaključan. Pokušajte kasnije."));
        PspUser locked = userRepository.findById(user.getId()).orElseThrow();
        assertThat(locked.getLockedUntil()).isNotNull();
        assertThat(locked.getFailedLoginCount()).isZero();
        assertThat(auditCount(user.getUsername(), AuditActions.ACCOUNT_LOCKED, AuditOutcome.FAILURE)).isEqualTo(1);
        assertThat(auditCount(user.getUsername(), AuditActions.LOGIN, AuditOutcome.FAILURE)).isEqualTo(6);
    }

    @Test
    void wrongTotpCodesCountAsFailedAttempts() throws Exception {
        PspUser user = mfaUser("totp");
        for (int i = 0; i < 5; i++) {
            JsonNode login = body(postAs("/api/v1/auth/login", null,
                    Map.of("username", user.getUsername(), "password", STRONG_PASSWORD))
                    .andExpect(jsonPath("$.step").value("MFA_VERIFY")));
            postAs("/api/v1/auth/mfa/verify", login.get("token").asText(),
                    Map.of("code", wrongCode(TEST_TOTP_SECRET)))
                    .andExpect(status().isUnauthorized());
        }
        postAs("/api/v1/auth/login", null, Map.of("username", user.getUsername(), "password", STRONG_PASSWORD))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Nalog je privremeno zaključan. Pokušajte kasnije."));
    }

    @Test
    void codeFormatIsValidated() throws Exception {
        PspUser user = mfaUser("format");
        JsonNode login = body(postAs("/api/v1/auth/login", null,
                Map.of("username", user.getUsername(), "password", STRONG_PASSWORD)));
        postAs("/api/v1/auth/mfa/verify", login.get("token").asText(), Map.of("code", "12ab"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("code"));
    }

    @Test
    void userOfSuspendedMerchantCannotLogIn() throws Exception {
        String adminToken = superAdminToken();
        JsonNode merchant = createMerchantViaApi(adminToken);
        patchAs("/api/v1/admin/merchants/" + merchant.get("merchantId").asText() + "/status", adminToken,
                Map.of("status", "SUSPENDED")).andExpect(status().isOk());
        postAs("/api/v1/auth/login", null, Map.of("username", merchant.get("adminUsername").asText(),
                "password", merchant.get("temporaryPassword").asText()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Nalog klijenta je suspendovan"));
    }

    private PspUser mfaUser(String prefix) {
        PspUser user = new PspUser();
        user.setUsername(unique(prefix));
        user.setEmail(user.getUsername() + "@psp.test");
        user.setPasswordHash(passwordEncoder.encode(STRONG_PASSWORD));
        user.setRole(UserRole.SUPER_ADMIN);
        user.setMustChangePassword(false);
        user.setMfaEnabled(true);
        user.setMfaSecretEncrypted(secretCipher.encrypt(TEST_TOTP_SECRET));
        return userRepository.save(user);
    }

    /** A 6-digit code that is not valid in any accepted time step. */
    private String wrongCode(String secret) {
        long step = totpService.currentStep();
        for (int candidate = 0; candidate < 1_000_000; candidate++) {
            String code = String.format("%06d", candidate);
            boolean valid = false;
            for (long s = step - 2; s <= step + 2; s++) {
                valid |= code.equals(totpService.codeForStep(secret, s));
            }
            if (!valid) {
                return code;
            }
        }
        throw new IllegalStateException();
    }
}
