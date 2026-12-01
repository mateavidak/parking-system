package rs.ac.uns.ftn.sep.psp.merchant;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import rs.ac.uns.ftn.sep.psp.api.ApiException;
import rs.ac.uns.ftn.sep.psp.api.PageResponse;
import rs.ac.uns.ftn.sep.psp.config.DashboardProperties;
import rs.ac.uns.ftn.sep.psp.domain.Merchant;
import rs.ac.uns.ftn.sep.psp.domain.MerchantPaymentMethod;
import rs.ac.uns.ftn.sep.psp.domain.PaymentMethod;
import rs.ac.uns.ftn.sep.psp.domain.PspTransaction;
import rs.ac.uns.ftn.sep.psp.domain.PspTransactionStatus;
import rs.ac.uns.ftn.sep.psp.merchant.MerchantDtos.CredentialsResponse;
import rs.ac.uns.ftn.sep.psp.merchant.MerchantDtos.MerchantPaymentMethodView;
import rs.ac.uns.ftn.sep.psp.merchant.MerchantDtos.SettingsRequest;
import rs.ac.uns.ftn.sep.psp.merchant.MerchantDtos.SettingsResponse;
import rs.ac.uns.ftn.sep.psp.merchant.MerchantDtos.TransactionView;
import rs.ac.uns.ftn.sep.psp.merchant.MerchantDtos.UpdatePaymentMethodRequest;
import rs.ac.uns.ftn.sep.psp.repository.MerchantPaymentMethodRepository;
import rs.ac.uns.ftn.sep.psp.repository.MerchantRepository;
import rs.ac.uns.ftn.sep.psp.repository.PaymentMethodRepository;
import rs.ac.uns.ftn.sep.psp.repository.PspTransactionRepository;
import rs.ac.uns.ftn.sep.psp.security.ApiKeyHasher;
import rs.ac.uns.ftn.sep.psp.security.SecretCipher;
import rs.ac.uns.ftn.sep.psp.security.SecretGenerator;
import rs.ac.uns.ftn.sep.psp.service.AuditActions;
import rs.ac.uns.ftn.sep.psp.service.AuditService;

/**
 * Merchant self-service (SD-11). The merchant id always comes from the JWT of the caller.
 */
@Service
public class MerchantService {

    static final String URLS_REQUIRED = "Prvo podesite URL-ove za povratak i obaveštenja";
    static final String LAST_ACTIVE = "Klijent mora imati bar jedan aktivan način plaćanja";
    static final String CONFIG_REQUIRED = "Za aktivaciju je potrebno uneti podešavanja načina plaćanja";

    private final MerchantRepository merchantRepository;
    private final PaymentMethodRepository paymentMethodRepository;
    private final MerchantPaymentMethodRepository merchantPaymentMethodRepository;
    private final PspTransactionRepository transactionRepository;
    private final MerchantConfigService configService;
    private final ApiKeyHasher apiKeyHasher;
    private final SecretCipher secretCipher;
    private final SecretGenerator secretGenerator;
    private final AuditService auditService;
    private final DashboardProperties dashboard;
    private final TransactionTemplate tx;

    public MerchantService(MerchantRepository merchantRepository, PaymentMethodRepository paymentMethodRepository,
            MerchantPaymentMethodRepository merchantPaymentMethodRepository,
            PspTransactionRepository transactionRepository, MerchantConfigService configService,
            ApiKeyHasher apiKeyHasher, SecretCipher secretCipher, SecretGenerator secretGenerator,
            AuditService auditService, DashboardProperties dashboard, PlatformTransactionManager transactionManager) {
        this.merchantRepository = merchantRepository;
        this.paymentMethodRepository = paymentMethodRepository;
        this.merchantPaymentMethodRepository = merchantPaymentMethodRepository;
        this.transactionRepository = transactionRepository;
        this.configService = configService;
        this.apiKeyHasher = apiKeyHasher;
        this.secretCipher = secretCipher;
        this.secretGenerator = secretGenerator;
        this.auditService = auditService;
        this.dashboard = dashboard;
        this.tx = new TransactionTemplate(transactionManager);
    }

    public SettingsResponse settings(UUID merchantId) {
        return settingsView(load(merchantId));
    }

    public SettingsResponse updateSettings(UUID merchantId, SettingsRequest request, String actor) {
        Merchant merchant = load(merchantId);
        merchant.setSuccessUrl(request.successUrl().trim());
        merchant.setFailedUrl(request.failedUrl().trim());
        merchant.setErrorUrl(request.errorUrl().trim());
        merchant.setWebhookUrl(request.webhookUrl().trim());
        merchant = merchantRepository.save(merchant);
        auditService.success(actor, AuditActions.MERCHANT_SETTINGS_UPDATE, AuditActions.ENTITY_MERCHANT,
                merchantId, "redirect and webhook URLs updated");
        return settingsView(merchant);
    }

    public List<MerchantPaymentMethodView> paymentMethods(UUID merchantId) {
        Map<String, MerchantPaymentMethod> subscriptions = merchantPaymentMethodRepository
                .findAllByMerchantId(merchantId).stream()
                .collect(Collectors.toMap(s -> s.getPaymentMethod().getCode(), Function.identity()));
        return paymentMethodRepository.findAllByActiveTrueOrderByCodeAsc().stream()
                .map(method -> view(method, subscriptions.get(method.getCode())))
                .toList();
    }

    public MerchantPaymentMethodView updatePaymentMethod(UUID merchantId, String code,
            UpdatePaymentMethodRequest request, String actor) {
        boolean activate = request.active();
        try {
            MerchantPaymentMethodView saved = tx.execute(status -> {
                // Lock the merchant and all of its subscriptions so two parallel requests cannot
                // deactivate the last active methods at the same time.
                Merchant merchant = merchantRepository.findByIdForUpdate(merchantId)
                        .orElseThrow(() -> ApiException.notFound("Klijent nije pronađen"));
                List<MerchantPaymentMethod> locked = merchantPaymentMethodRepository
                        .findAllByMerchantIdForUpdate(merchantId);
                PaymentMethod method = paymentMethodRepository.findByCode(code)
                        .filter(PaymentMethod::isActive)
                        .orElseThrow(() -> ApiException.notFound("Način plaćanja nije dostupan"));
                MerchantPaymentMethod subscription = locked.stream()
                        .filter(s -> s.getPaymentMethod().getId().equals(method.getId()))
                        .findFirst()
                        .orElseGet(() -> new MerchantPaymentMethod(merchantId, method));

                if (request.config() != null) {
                    subscription.setConfigEncrypted(configService.validateAndEncrypt(code, request.config(),
                            subscription.getConfigEncrypted()));
                }
                if (activate && !subscription.isActive()) {
                    if (!merchant.hasAllUrls()) {
                        throw ApiException.conflict(URLS_REQUIRED);
                    }
                    if (subscription.getConfigEncrypted() == null) {
                        throw ApiException.badRequest(CONFIG_REQUIRED);
                    }
                }
                if (!activate && subscription.isActive()) {
                    long otherActive = locked.stream()
                            .filter(s -> s != subscription && s.isActive() && s.getPaymentMethod().isActive())
                            .count();
                    if (otherActive == 0) {
                        throw ApiException.conflict(LAST_ACTIVE);
                    }
                }
                subscription.setActive(activate);
                return view(method, merchantPaymentMethodRepository.saveAndFlush(subscription));
            });
            auditService.success(actor, AuditActions.PAYMENT_METHOD_UPDATE, AuditActions.ENTITY_MERCHANT_PAYMENT_METHOD,
                    code, "merchantId=" + merchantId + ", method=" + code + ", active=" + activate
                            + ", configChanged=" + (request.config() != null));
            return saved;
        } catch (ApiException ex) {
            String action = LAST_ACTIVE.equals(ex.getMessage()) ? AuditActions.PAYMENT_METHOD_DEACTIVATE
                    : AuditActions.PAYMENT_METHOD_UPDATE;
            auditService.failure(actor, action, AuditActions.ENTITY_MERCHANT_PAYMENT_METHOD, null,
                    "merchantId=" + merchantId + ", method=" + code + ": " + ex.getMessage());
            throw ex;
        }
    }

    public CredentialsResponse rotateCredentials(UUID merchantId, String actor) {
        String apiKey = apiKeyHasher.generate();
        String sharedSecret = secretGenerator.sharedSecret();
        Merchant merchant = tx.execute(status -> {
            Merchant m = merchantRepository.findByIdForUpdate(merchantId)
                    .orElseThrow(() -> ApiException.notFound("Klijent nije pronađen"));
            m.setApiKeyHash(apiKeyHasher.hash(apiKey));
            m.setWebhookSecretEncrypted(secretCipher.encrypt(sharedSecret));
            return m;
        });
        auditService.success(actor, AuditActions.MERCHANT_CREDENTIALS_ROTATE, AuditActions.ENTITY_MERCHANT,
                merchantId, "API key and shared secret rotated");
        return new CredentialsResponse(merchant.getMerchantCode(), apiKey, sharedSecret);
    }

    public PageResponse<TransactionView> transactions(UUID merchantId, PspTransactionStatus status, Integer page,
            Integer size) {
        int pageNumber = page == null ? 0 : page;
        int pageSize = size == null ? dashboard.defaultPageSize() : size;
        if (pageNumber < 0 || pageSize < 1 || pageSize > dashboard.maxPageSize()) {
            throw ApiException.badRequest("Neispravna stranica ili veličina stranice (najviše " + dashboard.maxPageSize() + ")");
        }
        Pageable pageable = PageRequest.of(pageNumber, pageSize, Sort.by(Sort.Direction.DESC, "createdAt"));
        var result = status == null
                ? transactionRepository.findAllByMerchantId(merchantId, pageable)
                : transactionRepository.findAllByMerchantIdAndStatus(merchantId, status, pageable);
        return PageResponse.of(result, MerchantService::transactionView);
    }

    private static TransactionView transactionView(PspTransaction t) {
        return new TransactionView(t.getMerchantOrderId(), t.getId(), t.getAmount(), t.getCurrency(), t.getStatus(),
                t.getPaymentMethodCode(), t.getCreatedAt(), t.getUpdatedAt());
    }

    private MerchantPaymentMethodView view(PaymentMethod method, MerchantPaymentMethod subscription) {
        boolean configured = subscription != null && subscription.getConfigEncrypted() != null;
        return new MerchantPaymentMethodView(method.getCode(), method.getName(), method.getPluginType().name(),
                subscription != null && subscription.isActive(), configured,
                configured ? configService.masked(subscription.getConfigEncrypted()) : null,
                configService.requiredFields(method.getCode()));
    }

    private Merchant load(UUID merchantId) {
        return merchantRepository.findById(merchantId)
                .orElseThrow(() -> ApiException.notFound("Klijent nije pronađen"));
    }

    private static SettingsResponse settingsView(Merchant m) {
        return new SettingsResponse(m.getMerchantCode(), m.getName(), m.getSuccessUrl(), m.getFailedUrl(),
                m.getErrorUrl(), m.getWebhookUrl());
    }
}
