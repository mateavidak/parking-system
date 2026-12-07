package rs.ac.uns.ftn.sep.psp.admin;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import rs.ac.uns.ftn.sep.psp.admin.AdminDtos.CreateMerchantRequest;
import rs.ac.uns.ftn.sep.psp.admin.AdminDtos.CreateMerchantResponse;
import rs.ac.uns.ftn.sep.psp.admin.AdminDtos.MerchantSummary;
import rs.ac.uns.ftn.sep.psp.admin.AdminDtos.ResetPasswordResponse;
import rs.ac.uns.ftn.sep.psp.api.ApiException;
import rs.ac.uns.ftn.sep.psp.config.DashboardProperties;
import rs.ac.uns.ftn.sep.psp.domain.Merchant;
import rs.ac.uns.ftn.sep.psp.domain.MerchantStatus;
import rs.ac.uns.ftn.sep.psp.domain.PasswordHistory;
import rs.ac.uns.ftn.sep.psp.domain.PspUser;
import rs.ac.uns.ftn.sep.psp.domain.UserRole;
import rs.ac.uns.ftn.sep.psp.repository.MerchantPaymentMethodRepository;
import rs.ac.uns.ftn.sep.psp.repository.MerchantRepository;
import rs.ac.uns.ftn.sep.psp.repository.PasswordHistoryRepository;
import rs.ac.uns.ftn.sep.psp.repository.PspUserRepository;
import rs.ac.uns.ftn.sep.psp.security.ApiKeyHasher;
import rs.ac.uns.ftn.sep.psp.security.SecretCipher;
import rs.ac.uns.ftn.sep.psp.security.SecretGenerator;
import rs.ac.uns.ftn.sep.psp.service.AuditActions;
import rs.ac.uns.ftn.sep.psp.service.AuditService;

/** Merchant registration and management by the super admin (SD-10). */
@Service
public class AdminMerchantService {

    private static final int MAX_CODE_ATTEMPTS = 20;

    private final MerchantRepository merchantRepository;
    private final PspUserRepository userRepository;
    private final PasswordHistoryRepository historyRepository;
    private final MerchantPaymentMethodRepository merchantPaymentMethodRepository;
    private final ApiKeyHasher apiKeyHasher;
    private final SecretCipher secretCipher;
    private final SecretGenerator secretGenerator;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;
    private final DashboardProperties dashboard;
    private final TransactionTemplate tx;

    public AdminMerchantService(MerchantRepository merchantRepository, PspUserRepository userRepository,
            PasswordHistoryRepository historyRepository,
            MerchantPaymentMethodRepository merchantPaymentMethodRepository, ApiKeyHasher apiKeyHasher,
            SecretCipher secretCipher, SecretGenerator secretGenerator, PasswordEncoder passwordEncoder,
            AuditService auditService, DashboardProperties dashboard, PlatformTransactionManager transactionManager) {
        this.merchantRepository = merchantRepository;
        this.userRepository = userRepository;
        this.historyRepository = historyRepository;
        this.merchantPaymentMethodRepository = merchantPaymentMethodRepository;
        this.apiKeyHasher = apiKeyHasher;
        this.secretCipher = secretCipher;
        this.secretGenerator = secretGenerator;
        this.passwordEncoder = passwordEncoder;
        this.auditService = auditService;
        this.dashboard = dashboard;
        this.tx = new TransactionTemplate(transactionManager);
    }

    public List<MerchantSummary> list() {
        List<Merchant> merchants = merchantRepository.findAll();
        Map<UUID, String> admins = userRepository
                .findAllByMerchantIdInAndRole(merchants.stream().map(Merchant::getId).toList(), UserRole.MERCHANT_ADMIN)
                .stream()
                .collect(Collectors.toMap(PspUser::getMerchantId, PspUser::getUsername, (a, b) -> a));
        return merchants.stream()
                .sorted(Comparator.comparing(Merchant::getCreatedAt).reversed())
                .map(m -> new MerchantSummary(m.getId(), m.getMerchantCode(), m.getName(), m.getStatus(),
                        admins.get(m.getId()), merchantPaymentMethodRepository.countActiveForMerchant(m.getId()),
                        m.getCreatedAt()))
                .toList();
    }

    public CreateMerchantResponse create(CreateMerchantRequest request, String actor) {
        String name = request.name().trim();
        String username = request.adminUsername().trim();
        String email = request.adminEmail().trim();
        String conflict = merchantRepository.existsByNameIgnoreCase(name) ? "Klijent sa tim nazivom već postoji"
                : userRepository.existsByUsernameIgnoreCase(username) ? "Korisničko ime je zauzeto"
                : userRepository.existsByEmailIgnoreCase(email) ? "E-mail adresa je već u upotrebi"
                : null;
        if (conflict != null) {
            auditService.failure(actor, AuditActions.MERCHANT_REGISTERED, AuditActions.ENTITY_MERCHANT, null,
                    "duplicate: " + conflict);
            throw ApiException.conflict(conflict);
        }

        String apiKey = apiKeyHasher.generate();
        String sharedSecret = secretGenerator.sharedSecret();
        String temporaryPassword = secretGenerator.temporaryPassword();
        Merchant saved;
        try {
            saved = tx.execute(status -> {
                Merchant merchant = new Merchant();
                merchant.setMerchantCode(newMerchantCode());
                merchant.setName(name);
                merchant.setStatus(MerchantStatus.ACTIVE);
                merchant.setApiKeyHash(apiKeyHasher.hash(apiKey));
                merchant.setWebhookSecretEncrypted(secretCipher.encrypt(sharedSecret));
                merchant = merchantRepository.saveAndFlush(merchant);

                PspUser admin = new PspUser();
                admin.setUsername(username);
                admin.setEmail(email);
                admin.setPasswordHash(passwordEncoder.encode(temporaryPassword));
                admin.setRole(UserRole.MERCHANT_ADMIN);
                admin.setMerchantId(merchant.getId());
                admin.setMustChangePassword(true);
                userRepository.saveAndFlush(admin);
                return merchant;
            });
        } catch (DataIntegrityViolationException ex) {
            auditService.failure(actor, AuditActions.MERCHANT_REGISTERED, AuditActions.ENTITY_MERCHANT, null,
                    "duplicate name, username or email");
            throw ApiException.conflict("Klijent, korisničko ime ili e-mail već postoji");
        }
        auditService.success(actor, AuditActions.MERCHANT_REGISTERED, AuditActions.ENTITY_MERCHANT, saved.getId(),
                "merchantCode=" + saved.getMerchantCode() + ", adminUsername=" + username);
        return new CreateMerchantResponse(saved.getId(), saved.getMerchantCode(), apiKey, sharedSecret, username,
                temporaryPassword);
    }

    public MerchantSummary changeStatus(UUID merchantId, MerchantStatus newStatus, String actor) {
        Merchant merchant = tx.execute(status -> {
            Merchant m = merchantRepository.findByIdForUpdate(merchantId)
                    .orElseThrow(() -> ApiException.notFound("Klijent nije pronađen"));
            m.setStatus(newStatus);
            // Existing dashboard sessions of the merchant's users are revoked.
            userRepository.findAllByMerchantId(merchantId).forEach(PspUser::incrementTokenVersion);
            return m;
        });
        auditService.success(actor, AuditActions.MERCHANT_STATUS_CHANGE, AuditActions.ENTITY_MERCHANT, merchantId,
                "status=" + newStatus);
        return list().stream().filter(s -> s.id().equals(merchant.getId())).findFirst().orElseThrow();
    }

    public ResetPasswordResponse resetAdminPassword(UUID merchantId, String actor) {
        if (!merchantRepository.existsById(merchantId)) {
            throw ApiException.notFound("Klijent nije pronađen");
        }
        String temporaryPassword = secretGenerator.temporaryPassword();
        PspUser admin = tx.execute(status -> {
            PspUser user = userRepository.findFirstByMerchantIdAndRole(merchantId, UserRole.MERCHANT_ADMIN)
                    .orElseThrow(() -> ApiException.notFound("Administrator klijenta nije pronađen"));
            historyRepository.save(new PasswordHistory(user.getId(), user.getPasswordHash()));
            user.setPasswordHash(passwordEncoder.encode(temporaryPassword));
            user.setMustChangePassword(true);
            user.setLockedUntil(null);
            user.setFailedLoginCount(0);
            user.incrementTokenVersion();
            return user;
        });
        auditService.success(actor, AuditActions.MERCHANT_ADMIN_PASSWORD_RESET, AuditActions.ENTITY_USER,
                admin.getId(), "merchantId=" + merchantId);
        return new ResetPasswordResponse(merchantId, admin.getUsername(), temporaryPassword);
    }

    /**
     * Lost phone: the merchant's administrator sets up MFA again at the next login. Password and failed
     * attempts stay unchanged; every token is revoked. Only MERCHANT_ADMIN users can be reset here.
     */
    public void resetAdminMfa(UUID merchantId, String actor) {
        try {
            tx.executeWithoutResult(status -> {
                if (!merchantRepository.existsById(merchantId)) {
                    throw ApiException.notFound("Klijent nije pronađen");
                }
                PspUser user = userRepository.findFirstByMerchantIdAndRole(merchantId, UserRole.MERCHANT_ADMIN)
                        .orElseThrow(() -> ApiException.notFound("Administrator klijenta nije pronađen"));
                user.setMfaEnabled(false);
                user.setMfaSecretEncrypted(null);
                user.setMfaLastUsedStep(null);
                user.incrementTokenVersion();
            });
        } catch (ApiException ex) {
            auditService.failure(actor, AuditActions.ADMIN_MFA_RESET, AuditActions.ENTITY_MERCHANT, merchantId,
                    ex.getMessage());
            throw ex;
        }
        auditService.success(actor, AuditActions.ADMIN_MFA_RESET, AuditActions.ENTITY_MERCHANT, merchantId, null);
    }

    private String newMerchantCode() {
        for (int i = 0; i < MAX_CODE_ATTEMPTS; i++) {
            String code = dashboard.merchantCodePrefix()
                    + secretGenerator.randomString(dashboard.merchantCodeAlphabet(), dashboard.merchantCodeLength());
            if (!merchantRepository.existsByMerchantCode(code)) {
                return code;
            }
        }
        throw new IllegalStateException("Unable to generate a unique merchant code");
    }

}
