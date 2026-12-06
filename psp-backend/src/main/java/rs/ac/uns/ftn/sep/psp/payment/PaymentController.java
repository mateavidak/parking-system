package rs.ac.uns.ftn.sep.psp.payment;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import rs.ac.uns.ftn.sep.psp.payment.PaymentDtos.InitiatePaymentRequest;
import rs.ac.uns.ftn.sep.psp.payment.PaymentDtos.InitiatePaymentResponse;
import rs.ac.uns.ftn.sep.psp.payment.PaymentDtos.PaymentStatusResponse;
import rs.ac.uns.ftn.sep.psp.security.MerchantPrincipal;

/** Merchant API (Z3: API key + HMAC, checked by MerchantApiAuthenticationFilter). */
@RestController
@RequestMapping("/api/v1/payments")
public class PaymentController {

    private final PaymentService service;

    public PaymentController(PaymentService service) {
        this.service = service;
    }

    @PostMapping
    ResponseEntity<InitiatePaymentResponse> initiate(@AuthenticationPrincipal MerchantPrincipal merchant,
            @RequestBody InitiatePaymentRequest request) {
        PaymentService.InitiateResult result = service.initiate(merchant, request);
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result.response());
    }

    @GetMapping("/{merchantOrderId}/status")
    PaymentStatusResponse status(@AuthenticationPrincipal MerchantPrincipal merchant,
            @PathVariable String merchantOrderId) {
        return service.status(merchant, merchantOrderId);
    }

    /** Spec 6b: status by the bank's GLOBAL_TRANSACTION_ID, same response as by merchantOrderId. */
    @GetMapping("/by-global-transaction/{globalTransactionId}/status")
    PaymentStatusResponse statusByGlobalTransactionId(@AuthenticationPrincipal MerchantPrincipal merchant,
            @PathVariable String globalTransactionId) {
        return service.statusByGlobalTransactionId(merchant, globalTransactionId);
    }
}
