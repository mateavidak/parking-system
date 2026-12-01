package rs.ac.uns.ftn.sep.psp.admin;

import java.util.List;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import rs.ac.uns.ftn.sep.psp.admin.AdminDtos.CreatePaymentMethodRequest;
import rs.ac.uns.ftn.sep.psp.admin.AdminDtos.PaymentMethodView;
import rs.ac.uns.ftn.sep.psp.admin.AdminDtos.UpdatePaymentMethodRequest;
import rs.ac.uns.ftn.sep.psp.api.ApiException;
import rs.ac.uns.ftn.sep.psp.domain.PaymentMethod;
import rs.ac.uns.ftn.sep.psp.domain.PluginType;
import rs.ac.uns.ftn.sep.psp.plugin.HealthStatus;
import rs.ac.uns.ftn.sep.psp.plugin.PaymentPluginRegistry;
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

    private final PaymentMethodRepository repository;
    private final PaymentPluginRegistry registry;
    private final AuditService auditService;

    public AdminPaymentMethodService(PaymentMethodRepository repository, PaymentPluginRegistry registry,
            AuditService auditService) {
        this.repository = repository;
        this.registry = registry;
        this.auditService = auditService;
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
        PaymentMethod method = find(code);
        method.setActive(active);
        method = repository.save(method);
        registry.reload();
        auditService.success(actor, AuditActions.PAYMENT_METHOD_GLOBAL_STATUS, AuditActions.ENTITY_PAYMENT_METHOD,
                code, "active=" + active);
        return view(method);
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
