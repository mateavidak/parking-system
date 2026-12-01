package rs.ac.uns.ftn.sep.psp.merchant;

import java.util.List;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import rs.ac.uns.ftn.sep.psp.api.PageResponse;
import rs.ac.uns.ftn.sep.psp.domain.PspTransactionStatus;
import rs.ac.uns.ftn.sep.psp.merchant.MerchantDtos.CredentialsResponse;
import rs.ac.uns.ftn.sep.psp.merchant.MerchantDtos.MerchantPaymentMethodView;
import rs.ac.uns.ftn.sep.psp.merchant.MerchantDtos.SettingsRequest;
import rs.ac.uns.ftn.sep.psp.merchant.MerchantDtos.SettingsResponse;
import rs.ac.uns.ftn.sep.psp.merchant.MerchantDtos.TransactionView;
import rs.ac.uns.ftn.sep.psp.merchant.MerchantDtos.UpdatePaymentMethodRequest;
import rs.ac.uns.ftn.sep.psp.security.CurrentUser;
import rs.ac.uns.ftn.sep.psp.service.ActorResolver;

/**
 * Merchant admin API (ROLE_MERCHANT_ADMIN + SCOPE_FULL). The merchant is ALWAYS taken from the
 * token, never from the path.
 */
@RestController
@RequestMapping("/api/v1/merchant")
public class MerchantController {

    private final MerchantService merchantService;
    private final ActorResolver actorResolver;

    public MerchantController(MerchantService merchantService, ActorResolver actorResolver) {
        this.merchantService = merchantService;
        this.actorResolver = actorResolver;
    }

    @GetMapping("/settings")
    SettingsResponse settings(@AuthenticationPrincipal Jwt jwt) {
        return merchantService.settings(CurrentUser.merchantId(jwt));
    }

    @PutMapping("/settings")
    SettingsResponse updateSettings(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody SettingsRequest request) {
        return merchantService.updateSettings(CurrentUser.merchantId(jwt), request, actorResolver.actor(jwt));
    }

    @GetMapping("/payment-methods")
    List<MerchantPaymentMethodView> paymentMethods(@AuthenticationPrincipal Jwt jwt) {
        return merchantService.paymentMethods(CurrentUser.merchantId(jwt));
    }

    @PutMapping("/payment-methods/{code}")
    MerchantPaymentMethodView updatePaymentMethod(@AuthenticationPrincipal Jwt jwt, @PathVariable String code,
            @Valid @RequestBody UpdatePaymentMethodRequest request) {
        return merchantService.updatePaymentMethod(CurrentUser.merchantId(jwt), code, request,
                actorResolver.actor(jwt));
    }

    @PostMapping("/credentials/rotate")
    CredentialsResponse rotateCredentials(@AuthenticationPrincipal Jwt jwt) {
        return merchantService.rotateCredentials(CurrentUser.merchantId(jwt), actorResolver.actor(jwt));
    }

    @GetMapping("/transactions")
    PageResponse<TransactionView> transactions(@AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) PspTransactionStatus status,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return merchantService.transactions(CurrentUser.merchantId(jwt), status, page, size);
    }
}
