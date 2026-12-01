package rs.ac.uns.ftn.sep.psp.auth;

import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonInclude;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Request and response bodies of {@code /api/v1/auth}. */
public final class AuthDtos {

    private AuthDtos() {
    }

    public record LoginRequest(
            @NotBlank(message = "Korisničko ime je obavezno")
            @Size(max = 100, message = "Korisničko ime može imati najviše 100 karaktera")
            String username,
            @NotBlank(message = "Lozinka je obavezna")
            @Size(max = 128, message = "Lozinka je predugačka")
            String password) {
    }

    public record ChangePasswordRequest(
            @NotBlank(message = "Trenutna lozinka je obavezna")
            @Size(max = 128, message = "Lozinka je predugačka")
            String currentPassword,
            @NotBlank(message = "Nova lozinka je obavezna")
            @Size(max = 128, message = "Lozinka je predugačka")
            String newPassword) {
    }

    public record CodeRequest(
            @NotBlank(message = "Verifikacioni kod je obavezan")
            @Pattern(regexp = "^\\d{6}$", message = "Verifikacioni kod mora imati 6 cifara")
            String code) {
    }

    /** Next login step (with a short-lived step token) or DONE (with the access token). */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record LoginStepResponse(
            LoginStep step,
            String token,
            String accessToken,
            String role,
            UUID merchantId,
            Long expiresIn) {

        static LoginStepResponse next(LoginStep step, String token) {
            return new LoginStepResponse(step, token, null, null, null, null);
        }

        static LoginStepResponse done(String accessToken, String role, UUID merchantId, long expiresIn) {
            return new LoginStepResponse(LoginStep.DONE, null, accessToken, role, merchantId, expiresIn);
        }
    }

    public enum LoginStep {
        PASSWORD_CHANGE,
        MFA_SETUP,
        MFA_VERIFY,
        DONE
    }

    public record MfaSetupResponse(String otpauthUri, String qrCodeDataUri, String secretForManualEntry) {
    }

    /** {@code idleTimeoutMinutes}: the dashboard logs the user out after this much inactivity. */
    public record MeResponse(String username, String email, String role, UUID merchantId, String merchantCode,
            String merchantName, int idleTimeoutMinutes) {
    }

    public record RefreshResponse(String accessToken, long expiresIn) {
    }
}
