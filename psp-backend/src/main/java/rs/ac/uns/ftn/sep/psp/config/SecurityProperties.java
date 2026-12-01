package rs.ac.uns.ftn.sep.psp.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Security settings from {@code app.security} (secrets come from environment variables). */
@ConfigurationProperties("app.security")
public record SecurityProperties(
        String masterKey,
        String apiKeyPepper,
        String jwtSecret,
        int accessTokenMinutes,
        int stepTokenMinutes,
        int maxFailedLogins,
        int lockoutMinutes,
        int idleTimeoutMinutes,
        int passwordHistorySize,
        int passwordMinLength,
        int passwordMaxLength,
        String totpIssuer,
        int totpAllowedDriftSteps,
        SuperAdmin superAdmin) {

    public record SuperAdmin(String username, String email, String initialPassword) {
    }
}
