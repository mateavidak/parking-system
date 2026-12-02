package rs.ac.uns.ftn.sep.bank.payment;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import rs.ac.uns.ftn.sep.bank.payment.PaymentRequestDtos.CreatePaymentRequest;
import rs.ac.uns.ftn.sep.bank.payment.PaymentRequestDtos.PaymentRequestResponse;
import rs.ac.uns.ftn.sep.bank.payment.PaymentRequestDtos.PaymentStatusResponse;
import rs.ac.uns.ftn.sep.bank.security.BankMerchantPrincipal;

/** REST API for the PSP (Z5). Authenticated by {@code BankApiAuthenticationFilter}. */
@RestController
@RequestMapping("/api/v1/payment-requests")
public class PaymentRequestController {

    private final PaymentRequestService service;

    public PaymentRequestController(PaymentRequestService service) {
        this.service = service;
    }

    @PostMapping
    ResponseEntity<PaymentRequestResponse> create(@AuthenticationPrincipal BankMerchantPrincipal merchant,
            @RequestBody CreatePaymentRequest body) {
        PaymentRequestService.CreateResult result = service.create(merchant, body);
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result.response());
    }

    @GetMapping("/status")
    PaymentStatusResponse status(@AuthenticationPrincipal BankMerchantPrincipal merchant,
            @RequestParam String bankMerchantId, @RequestParam String stan, @RequestParam String pspTimestamp) {
        return service.status(merchant, bankMerchantId, stan, pspTimestamp);
    }
}
