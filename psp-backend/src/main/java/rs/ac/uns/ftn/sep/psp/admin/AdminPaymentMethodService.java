package rs.ac.uns.ftn.sep.psp.admin;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import rs.ac.uns.ftn.sep.psp.admin.AdminDtos.AffectedMerchant;
import rs.ac.uns.ftn.sep.psp.admin.AdminDtos.CreatePaymentMethodRequest;
import rs.ac.uns.ftn.sep.psp.admin.AdminDtos.PaymentMethodView;
import rs.ac.uns.ftn.sep.psp.admin.AdminDtos.UpdatePaymentMethodRequest;
import rs.ac.uns.ftn.sep.psp.api.ApiException;
import rs.ac.uns.ftn.sep.psp.domain.Merchant;
import rs.ac.uns.ftn.sep.psp.domain.MerchantPaymentMethod;
import rs.ac.uns.ftn.sep.psp.domain.PaymentMethod;
import rs.ac.uns.ftn.sep.psp.domain.PluginType;
import rs.ac.uns.ftn.sep.psp.plugin.HealthStatus;
import rs.ac.uns.ftn.sep.psp.plugin.PaymentPluginRegistry;
import rs.ac.uns.ftn.sep.psp.repository.MerchantPaymentMethodRepository;
import rs.ac.uns.ftn.sep.psp.repository.MerchantRepository;
import rs.ac.uns.ftn.sep.psp.repository.PaymentMethodRepository;
import rs.ac.uns.ftn.sep.psp.service.AuditActions;
import rs.ac.uns.ftn.sep.psp.service.AuditService;

/**
 * Payment method registry management (SD-11). A new REMOTE plugin is registered only if its
 * {@code /actuator/health} answers UP; the registry is reloaded, so the PSP keeps running.
 */
@Service
public class AdminPaymentMethodService {

    static final String PLUGIN_UNAVAILABLE = "Plugin nije dostupan na navedenoj adresi";
    static final String METHOD_IN_USE =
            "Način plaćanja ne može biti isključen jer bi neki klijenti ostali bez aktivnog načina plaćanja.";

    private final PaymentMethodRepository repository;
    private final PaymentPluginRegistry registry;
    private final AuditService auditService;
    private final MerchantRepository merchantRepository;
    private final MerchantPaymentMethodRepository merchantPaymentMethodRepository;
    private final TransactionTemplate tx;

    public AdminPaymentMethodService(PaymentMethodRepository repository, PaymentPluginRegistry registry,
            AuditService auditService, MerchantRepository merchantRepository,
            MerchantPaymentMethodRepository merchantPaymentMethodRepository,
            PlatformTransactionManager transactionManager) {
        this.repository = repository;
        this.registry = registry;
        this.auditService = auditService;
        this.merchantRepository = merchantRepository;
        this.merchantPaymentMethodRepository = merchantPaymentMethodRepository;
        this.tx = new TransactionTemplate(transactionManager);
    }

    public List<PaymentMethodView> list() {
        return repository.findAllByOrderByCodeAsc().stream().map(this::view).toList();
    }

    public PaymentMethodView create(CreatePaymentMethodRequest request, String actor) {
        String code = request.code().trim();
        String baseUrl = normalize(request.baseUrl());
        if (repository.existsByCode(code)) {
            auditService.failure(actor, AuditActions.PAYMENT_METHOD_ADDED, AuditActions.ENTITY_PAYMENT_METHOD, code,
                    "duplicate code");
            throw ApiException.conflict("Način plaćanja sa tim kodom već postoji");
        }
        if (registry.checkHealth(baseUrl) != HealthStatus.UP) {
            auditService.failure(actor, AuditActions.PAYMENT_METHOD_ADDED, AuditActions.ENTITY_PAYMENT_METHOD, code,
                    "plugin health is not UP: " + baseUrl);
            throw ApiException.unprocessable(PLUGIN_UNAVAILABLE);
        }
        PaymentMethod method = new PaymentMethod();
        method.setCode(code);
        method.setName(request.name().trim());
        method.setPluginType(PluginType.REMOTE);
        method.setBaseUrl(baseUrl);
        method.setActive(true);
        try {
            method = repository.saveAndFlush(method);
        } catch (DataIntegrityViolationException ex) {
            throw ApiException.conflict("Način plaćanja sa tim kodom već postoji");
        }
        registry.reload();
        auditService.success(actor, AuditActions.PAYMENT_METHOD_ADDED, AuditActions.ENTITY_PAYMENT_METHOD, code,
                "REMOTE, baseUrl=" + baseUrl);
        return new PaymentMethodView(method.getCode(), method.getName(), method.getPluginType().name(),
                method.getBaseUrl(), method.isActive(), HealthStatus.UP);
    }

    public PaymentMethodView update(String code, UpdatePaymentMethodRequest request, String actor) {
        PaymentMethod method = find(code);
        method.setName(request.name().trim());
        if (method.getPluginType() == PluginType.REMOTE) {
            if (request.baseUrl() == null || request.baseUrl().isBlank()) {
                throw ApiException.badRequest("Adresa servisa je obavezna za REMOTE plugin");
            }
            String baseUrl = normalize(request.baseUrl());
            if (registry.checkHealth(baseUrl) != HealthStatus.UP) {
                auditService.failure(actor, AuditActions.PAYMENT_METHOD_EDIT, AuditActions.ENTITY_PAYMENT_METHOD,
                        code, "plugin health is not UP: " + baseUrl);
                throw ApiException.unprocessable(PLUGIN_UNAVAILABLE);
            }
            method.setBaseUrl(baseUrl);
        }
        method = repository.save(method);
        registry.reload();
        auditService.success(actor, AuditActions.PAYMENT_METHOD_EDIT, AuditActions.ENTITY_PAYMENT_METHOD, code,
                "name=" + method.getName() + (method.getBaseUrl() == null ? "" : ", baseUrl=" + method.getBaseUrl()));
        return view(method);
    }

    public PaymentMethodView changeStatus(String code, boolean active, String actor) {
        if (!active) {
            return deactivate(code, actor);
        }
        PaymentMethod method = find(code);
        method.setActive(true);
        method = repository.save(method);
        registry.reload();
        auditService.success(actor, AuditActions.PAYMENT_METHOD_GLOBAL_STATUS, AuditActions.ENTITY_PAYMENT_METHOD,
                code, "active=true");
        return view(method);
    }

    /**
     * Global deactivation keeps the rule "every merchant always has at least one active payment
     * method". In ONE transaction the ACTIVE merchants that use the method are locked in the same
     * order as in MerchantService (merchant row, then its subscriptions; merchants sorted by id), their
     * subscriptions are re-read and the method is switched off only if each of them keeps another
     * method that is active for the merchant and globally. Parallel requests of the merchant or of
     * another admin therefore wait for the same merchant lock.
     */
    private PaymentMethodView deactivate(String code, String actor) {
        PaymentMethod saved;
        try {
            saved = tx.execute(status -> {
                PaymentMethod method = find(code);
                List<AffectedMerchant> affected = new ArrayList<>();
                for (UUID merchantId : merchantPaymentMethodRepository.findMerchantIdsWithActiveMethod(code)) {
                    Merchant merchant = merchantRepository.findByIdForUpdate(merchantId).orElse(null);
                    List<MerchantPaymentMethod> subscriptions = merchantPaymentMethodRepository
                            .findAllByMerchantIdForUpdate(merchantId);
                    if (merchant == null || !merchant.isActive() || !hasActive(subscriptions, code)) {
                        continue;
                    }
                    boolean keepsAnother = subscriptions.stream()
                            .anyMatch(s -> s.isActive() && s.getPaymentMethod().isActive()
                                    && !code.equals(s.getPaymentMethod().getCode()));
                    if (!keepsAnother) {
                        affected.add(new AffectedMerchant(merchant.getMerchantCode(), merchant.getName()));
                    }
                }
                if (!affected.isEmpty()) {
                    throw ApiException.conflict(METHOD_IN_USE).withProperty("affectedMerchants", affected);
                }
                method.setActive(false);
                return repository.saveAndFlush(method);
            });
        } catch (ApiException ex) {
            if (METHOD_IN_USE.equals(ex.getMessage())) {
                Object affected = ex.getProperties().get("affectedMerchants");
                int count = affected instanceof List<?> list ? list.size() : 0;
                auditService.failure(actor, AuditActions.PAYMENT_METHOD_GLOBAL_STATUS,
                        AuditActions.ENTITY_PAYMENT_METHOD, code, "active=false rejected; affectedMerchants=" + count);
            }
            throw ex;
        }
        registry.reload();
        auditService.success(actor, AuditActions.PAYMENT_METHOD_GLOBAL_STATUS, AuditActions.ENTITY_PAYMENT_METHOD,
                code, "active=false");
        return view(saved);
    }

    private static boolean hasActive(List<MerchantPaymentMethod> subscriptions, String code) {
        return subscriptions.stream().anyMatch(s -> s.isActive() && code.equals(s.getPaymentMethod().getCode()));
    }

    private PaymentMethod find(String code) {
        return repository.findByCode(code).orElseThrow(() -> ApiException.notFound("Način plaćanja nije pronađen"));
    }

    private PaymentMethodView view(PaymentMethod method) {
        HealthStatus health = method.getPluginType() == PluginType.REMOTE ? registry.checkHealth(method.getBaseUrl())
                : null;
        return new PaymentMethodView(method.getCode(), method.getName(), method.getPluginType().name(),
                method.getBaseUrl(), method.isActive(), health);
    }

    private static String normalize(String url) {
        String trimmed = url.trim();
        return trimmed.endsWith("/") ? trimmed.substring(0, trimmed.length() - 1) : trimmed;
    }
}
