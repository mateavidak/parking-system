package rs.ac.uns.ftn.sep.psp.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.OptionalLong;
import java.util.UUID;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import rs.ac.uns.ftn.sep.psp.api.ApiException;
import rs.ac.uns.ftn.sep.psp.auth.AuthDtos.ChangePasswordRequest;
import rs.ac.uns.ftn.sep.psp.auth.AuthDtos.LoginRequest;
import rs.ac.uns.ftn.sep.psp.auth.AuthDtos.LoginStep;
import rs.ac.uns.ftn.sep.psp.auth.AuthDtos.LoginStepResponse;
import rs.ac.uns.ftn.sep.psp.auth.AuthDtos.MeResponse;
import rs.ac.uns.ftn.sep.psp.auth.AuthDtos.MfaSetupResponse;
import rs.ac.uns.ftn.sep.psp.auth.AuthDtos.RefreshResponse;
import rs.ac.uns.ftn.sep.psp.config.SecurityProperties;
import rs.ac.uns.ftn.sep.psp.domain.Merchant;
import rs.ac.uns.ftn.sep.psp.domain.PasswordHistory;
import rs.ac.uns.ftn.sep.psp.domain.PspUser;
import rs.ac.uns.ftn.sep.psp.domain.UserRole;
import rs.ac.uns.ftn.sep.psp.repository.MerchantRepository;
import rs.ac.uns.ftn.sep.psp.repository.PasswordHistoryRepository;
import rs.ac.uns.ftn.sep.psp.repository.PspUserRepository;
import rs.ac.uns.ftn.sep.psp.security.JwtService;
import rs.ac.uns.ftn.sep.psp.security.JwtService.IssuedToken;
import rs.ac.uns.ftn.sep.psp.security.PasswordPolicy;
import rs.ac.uns.ftn.sep.psp.security.SecretCipher;
import rs.ac.uns.ftn.sep.psp.security.TokenScope;
import rs.ac.uns.ftn.sep.psp.service.AuditActions;
import rs.ac.uns.ftn.sep.psp.service.AuditService;

/**
 * Dashboard login (SD-10, PCI DSS 8): password, mandatory password change, TOTP MFA, lockout after
 * failed attempts and token revocation through token_version.
 * <p>
 * Methods are intentionally not wrapped in one transaction: a failed attempt must be counted even
 * though the request ends with an error.
 */
@Service
public class AuthService {

    static final String INVALID_CREDENTIALS = "Pogrešno korisničko ime ili lozinka";
    static final String ACCOUNT_LOCKED = "Nalog je privremeno zaključan. Pokušajte kasnije.";
    static final String MERCHANT_SUSPENDED = "Nalog klijenta je suspendovan";
    static final String INVALID_CODE = "Verifikacioni kod nije ispravan.";

    private final PspUserRepository userRepository;
    private final MerchantRepository merchantRepository;
    private final PasswordHistoryRepository historyRepository;
    private final PasswordEncoder passwordEncoder;
    private final PasswordPolicy passwordPolicy;
    private final JwtService jwtService;
    private final TotpService totpService;
    private final SecretCipher secretCipher;
    private final AuditService auditService;
    private final SecurityProperties properties;
    private final Clock clock;
    /** BCrypt hash of a random value; checked for unknown users so response time does not reveal them. */
    private final String dummyHash;

    public AuthService(PspUserRepository userRepository, MerchantRepository merchantRepository,
            PasswordHistoryRepository historyRepository, PasswordEncoder passwordEncoder,
            PasswordPolicy passwordPolicy, JwtService jwtService, TotpService totpService, SecretCipher secretCipher,
            AuditService auditService, SecurityProperties properties, Clock clock) {
        this.userRepository = userRepository;
        this.merchantRepository = merchantRepository;
        this.historyRepository = historyRepository;
        this.passwordEncoder = passwordEncoder;
        this.passwordPolicy = passwordPolicy;
        this.jwtService = jwtService;
        this.totpService = totpService;
        this.secretCipher = secretCipher;
        this.auditService = auditService;
        this.properties = properties;
        this.clock = clock;
        this.dummyHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    public LoginStepResponse login(LoginRequest request) {
        String username = request.username().trim();
        PspUser user = userRepository.findByUsername(username).orElse(null);
        if (user == null) {
            passwordEncoder.matches(request.password(), dummyHash);
            auditService.failure(username, AuditActions.LOGIN, AuditActions.ENTITY_USER, null, "unknown user");
            throw ApiException.unauthorized(INVALID_CREDENTIALS);
        }
        if (user.isLocked(clock.instant())) {
            passwordEncoder.matches(request.password(), dummyHash);
            auditService.failure(username, AuditActions.LOGIN, AuditActions.ENTITY_USER, user.getId(),
                    "account locked");
            throw ApiException.unauthorized(ACCOUNT_LOCKED);
        }
        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            registerFailure(user, AuditActions.LOGIN, "wrong password");
            throw ApiException.unauthorized(INVALID_CREDENTIALS);
        }
        if (isMerchantSuspended(user)) {
            auditService.failure(username, AuditActions.LOGIN, AuditActions.ENTITY_USER, user.getId(),
                    "merchant suspended");
            throw ApiException.forbidden(MERCHANT_SUSPENDED);
        }
        LoginStepResponse response = nextStep(user);
        auditService.success(username, AuditActions.LOGIN, AuditActions.ENTITY_USER, user.getId(),
                "password verified; next step " + response.step());
        return response;
    }

    public LoginStepResponse changePassword(UUID userId, ChangePasswordRequest request) {
        PspUser user = loadActiveUser(userId);
        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            registerFailure(user, AuditActions.PASSWORD_CHANGE, "wrong current password");
            throw ApiException.badRequest("Trenutna lozinka nije ispravna");
        }
        List<String> violations = passwordPolicy.violations(request.newPassword(), user);
        if (!violations.isEmpty()) {
            auditService.failure(user.getUsername(), AuditActions.PASSWORD_CHANGE, AuditActions.ENTITY_USER,
                    user.getId(), "password policy violated");
            throw ApiException.badRequest("Lozinka ne ispunjava pravila", violations);
        }
        historyRepository.save(new PasswordHistory(user.getId(), user.getPasswordHash()));
        trimHistory(user.getId());
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        user.setMustChangePassword(false);
        user.setPasswordChangedAt(clock.instant());
        user.incrementTokenVersion();
        user = userRepository.save(user);
        auditService.success(user.getUsername(), AuditActions.PASSWORD_CHANGE, AuditActions.ENTITY_USER,
                user.getId(), null);
        return nextStep(user);
    }

    public MfaSetupResponse setupMfa(UUID userId) {
        PspUser user = loadActiveUser(userId);
        if (user.isMfaEnabled()) {
            throw ApiException.conflict("Dvofaktorska autentifikacija je već podešena");
        }
        String secret = totpService.newSecret();
        user.setMfaSecretEncrypted(secretCipher.encrypt(secret));
        userRepository.save(user);
        auditService.success(user.getUsername(), AuditActions.MFA_SETUP, AuditActions.ENTITY_USER, user.getId(),
                "new TOTP secret generated");
        return new MfaSetupResponse(totpService.otpauthUri(secret, user.getUsername()),
                totpService.qrCodeDataUri(secret, user.getUsername()), secret);
    }

    public LoginStepResponse confirmMfa(UUID userId, String code) {
        PspUser user = loadActiveUser(userId);
        if (user.isMfaEnabled()) {
            throw ApiException.conflict("Dvofaktorska autentifikacija je već podešena");
        }
        if (user.getMfaSecretEncrypted() == null) {
            throw ApiException.badRequest("Prvo pokrenite podešavanje dvofaktorske autentifikacije");
        }
        return completeMfa(user, code, AuditActions.MFA_CONFIRM);
    }

    public LoginStepResponse verifyMfa(UUID userId, String code) {
        PspUser user = loadActiveUser(userId);
        if (!user.isMfaEnabled() || user.getMfaSecretEncrypted() == null) {
            throw ApiException.badRequest("Dvofaktorska autentifikacija nije podešena");
        }
        return completeMfa(user, code, AuditActions.LOGIN_MFA);
    }

    public MeResponse me(UUID userId) {
        PspUser user = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.unauthorized("Potrebna je prijava"));
        Merchant merchant = user.getMerchantId() == null ? null
                : merchantRepository.findById(user.getMerchantId()).orElse(null);
        return new MeResponse(user.getUsername(), user.getEmail(), user.getRole().name(), user.getMerchantId(),
                merchant == null ? null : merchant.getMerchantCode(), merchant == null ? null : merchant.getName(),
                properties.idleTimeoutMinutes());
    }

    /**
     * Issues a new FULL token while the user is active. The token version is not changed, so other
     * tabs of the same user stay logged in; signature, expiry and token version were already checked
     * by the JWT validator. Successful refreshes are not audited (one per active session every few
     * minutes), failures are.
     */
    public RefreshResponse refresh(UUID userId) {
        PspUser user = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.unauthorized("Potrebna je prijava"));
        if (user.isLocked(clock.instant())) {
            auditService.failure(user.getUsername(), AuditActions.TOKEN_REFRESH, AuditActions.ENTITY_USER,
                    user.getId(), "account locked");
            throw ApiException.unauthorized(ACCOUNT_LOCKED);
        }
        if (isMerchantSuspended(user)) {
            auditService.failure(user.getUsername(), AuditActions.TOKEN_REFRESH, AuditActions.ENTITY_USER,
                    user.getId(), "merchant suspended");
            throw ApiException.forbidden(MERCHANT_SUSPENDED);
        }
        IssuedToken token = jwtService.issue(user, TokenScope.FULL);
        return new RefreshResponse(token.token(), token.expiresInSeconds());
    }

    public void logout(UUID userId) {
        userRepository.findById(userId).ifPresent(user -> {
            user.incrementTokenVersion();
            userRepository.save(user);
            auditService.success(user.getUsername(), AuditActions.LOGOUT, AuditActions.ENTITY_USER, user.getId(),
                    "all tokens revoked");
        });
    }

    private LoginStepResponse completeMfa(PspUser user, String code, String action) {
        String secret = secretCipher.decrypt(user.getMfaSecretEncrypted());
        OptionalLong step = totpService.verify(secret, code, user.getMfaLastUsedStep());
        if (step.isEmpty() || userRepository.markTotpStepUsed(user.getId(), step.getAsLong()) == 0) {
            registerFailure(user, action, "invalid or reused TOTP code");
            throw ApiException.unauthorized(INVALID_CODE);
        }
        PspUser fresh = userRepository.findById(user.getId()).orElseThrow();
        if (isMerchantSuspended(fresh)) {
            auditService.failure(fresh.getUsername(), action, AuditActions.ENTITY_USER, fresh.getId(),
                    "merchant suspended");
            throw ApiException.forbidden(MERCHANT_SUSPENDED);
        }
        fresh.setMfaEnabled(true);
        fresh.setFailedLoginCount(0);
        fresh.setLastLoginAt(clock.instant());
        // The step token is single-use: a new token version revokes it.
        fresh.incrementTokenVersion();
        fresh = userRepository.save(fresh);
        IssuedToken token = jwtService.issue(fresh, TokenScope.FULL);
        auditService.success(fresh.getUsername(), action, AuditActions.ENTITY_USER, fresh.getId(),
                "login completed");
        return LoginStepResponse.done(token.token(), fresh.getRole().name(), fresh.getMerchantId(),
                token.expiresInSeconds());
    }

    private LoginStepResponse nextStep(PspUser user) {
        if (user.isMustChangePassword()) {
            return LoginStepResponse.next(LoginStep.PASSWORD_CHANGE,
                    jwtService.issue(user, TokenScope.PASSWORD_CHANGE).token());
        }
        if (!user.isMfaEnabled()) {
            return LoginStepResponse.next(LoginStep.MFA_SETUP, jwtService.issue(user, TokenScope.MFA_SETUP).token());
        }
        return LoginStepResponse.next(LoginStep.MFA_VERIFY, jwtService.issue(user, TokenScope.MFA_PENDING).token());
    }

    /** Counts a failed attempt; after max-failed-logins the account is locked and the counter reset. */
    private void registerFailure(PspUser user, String action, String reason) {
        int failures = user.getFailedLoginCount() + 1;
        boolean lock = failures >= properties.maxFailedLogins();
        if (lock) {
            user.setLockedUntil(clock.instant().plus(Duration.ofMinutes(properties.lockoutMinutes())));
            user.setFailedLoginCount(0);
        } else {
            user.setFailedLoginCount(failures);
        }
        userRepository.save(user);
        auditService.failure(user.getUsername(), action, AuditActions.ENTITY_USER, user.getId(), reason);
        if (lock) {
            auditService.failure(user.getUsername(), AuditActions.ACCOUNT_LOCKED, AuditActions.ENTITY_USER,
                    user.getId(), "locked for " + properties.lockoutMinutes() + " min after "
                            + properties.maxFailedLogins() + " failed attempts");
        }
    }

    private void trimHistory(UUID userId) {
        List<PasswordHistory> history = historyRepository.findAllByUserIdOrderByCreatedAtDesc(userId);
        if (history.size() > properties.passwordHistorySize()) {
            historyRepository.deleteAll(history.subList(properties.passwordHistorySize(), history.size()));
        }
    }

    private boolean isMerchantSuspended(PspUser user) {
        return user.getRole() == UserRole.MERCHANT_ADMIN && merchantRepository.findById(user.getMerchantId())
                .map(merchant -> !merchant.isActive())
                .orElse(true);
    }

    private PspUser loadActiveUser(UUID userId) {
        PspUser user = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.unauthorized("Potrebna je prijava"));
        Instant now = clock.instant();
        if (user.isLocked(now)) {
            throw ApiException.unauthorized(ACCOUNT_LOCKED);
        }
        return user;
    }
}
