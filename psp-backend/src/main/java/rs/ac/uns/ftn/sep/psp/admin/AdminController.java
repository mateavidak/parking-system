package rs.ac.uns.ftn.sep.psp.admin;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import rs.ac.uns.ftn.sep.psp.admin.AdminDtos.AuditLogView;
import rs.ac.uns.ftn.sep.psp.admin.AdminDtos.CreateMerchantRequest;
import rs.ac.uns.ftn.sep.psp.admin.AdminDtos.CreateMerchantResponse;
import rs.ac.uns.ftn.sep.psp.admin.AdminDtos.CreatePaymentMethodRequest;
import rs.ac.uns.ftn.sep.psp.admin.AdminDtos.MerchantStatusRequest;
import rs.ac.uns.ftn.sep.psp.admin.AdminDtos.MerchantSummary;
import rs.ac.uns.ftn.sep.psp.admin.AdminDtos.PaymentMethodStatusRequest;
import rs.ac.uns.ftn.sep.psp.admin.AdminDtos.PaymentMethodView;
import rs.ac.uns.ftn.sep.psp.admin.AdminDtos.ResetPasswordResponse;
import rs.ac.uns.ftn.sep.psp.admin.AdminDtos.UpdatePaymentMethodRequest;
import rs.ac.uns.ftn.sep.psp.api.PageResponse;
import rs.ac.uns.ftn.sep.psp.domain.AuditOutcome;
import rs.ac.uns.ftn.sep.psp.service.ActorResolver;

/** Super admin API (ROLE_SUPER_ADMIN + SCOPE_FULL, enforced in SecurityConfig). */
@RestController
@RequestMapping("/api/v1/admin")
public class AdminController {

    private final AdminMerchantService merchantService;
    private final AdminPaymentMethodService paymentMethodService;
    private final AdminAuditLogService auditLogService;
    private final ActorResolver actorResolver;

    public AdminController(AdminMerchantService merchantService, AdminPaymentMethodService paymentMethodService,
            AdminAuditLogService auditLogService, ActorResolver actorResolver) {
        this.merchantService = merchantService;
        this.paymentMethodService = paymentMethodService;
        this.auditLogService = auditLogService;
        this.actorResolver = actorResolver;
    }

    @GetMapping("/merchants")
    List<MerchantSummary> merchants() {
        return merchantService.list();
    }

    @PostMapping("/merchants")
    @ResponseStatus(HttpStatus.CREATED)
    CreateMerchantResponse createMerchant(@AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CreateMerchantRequest request) {
        return merchantService.create(request, actorResolver.actor(jwt));
    }

    @PatchMapping("/merchants/{id}/status")
    MerchantSummary changeMerchantStatus(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
            @Valid @RequestBody MerchantStatusRequest request) {
        return merchantService.changeStatus(id, request.status(), actorResolver.actor(jwt));
    }

    @PostMapping("/merchants/{id}/admin/reset-password")
    ResetPasswordResponse resetAdminPassword(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return merchantService.resetAdminPassword(id, actorResolver.actor(jwt));
    }

    @PostMapping("/merchants/{id}/admin/reset-mfa")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void resetAdminMfa(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        merchantService.resetAdminMfa(id, actorResolver.actor(jwt));
    }

    @GetMapping("/payment-methods")
    List<PaymentMethodView> paymentMethods() {
        return paymentMethodService.list();
    }

    @PostMapping("/payment-methods")
    @ResponseStatus(HttpStatus.CREATED)
    PaymentMethodView createPaymentMethod(@AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CreatePaymentMethodRequest request) {
        return paymentMethodService.create(request, actorResolver.actor(jwt));
    }

    @PutMapping("/payment-methods/{code}")
    PaymentMethodView updatePaymentMethod(@AuthenticationPrincipal Jwt jwt, @PathVariable String code,
            @Valid @RequestBody UpdatePaymentMethodRequest request) {
        return paymentMethodService.update(code, request, actorResolver.actor(jwt));
    }

    @PatchMapping("/payment-methods/{code}/status")
    PaymentMethodView changePaymentMethodStatus(@AuthenticationPrincipal Jwt jwt, @PathVariable String code,
            @Valid @RequestBody PaymentMethodStatusRequest request) {
        return paymentMethodService.changeStatus(code, request.active(), actorResolver.actor(jwt));
    }

    @GetMapping("/audit-logs")
    PageResponse<AuditLogView> auditLogs(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) String actor,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) AuditOutcome outcome,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return auditLogService.search(from, to, actor, action, outcome, page, size);
    }
}
