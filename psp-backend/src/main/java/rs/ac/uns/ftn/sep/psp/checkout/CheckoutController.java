package rs.ac.uns.ftn.sep.psp.checkout;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import rs.ac.uns.ftn.sep.psp.checkout.CheckoutDtos.CheckoutView;
import rs.ac.uns.ftn.sep.psp.checkout.CheckoutDtos.SelectMethodRequest;
import rs.ac.uns.ftn.sep.psp.checkout.CheckoutDtos.SelectMethodResponse;

/** Public checkout endpoints (permitAll in SecurityConfig; protected by the one-time token). */
@RestController
@RequestMapping("/api/v1/checkout")
public class CheckoutController {

    private final CheckoutService service;

    public CheckoutController(CheckoutService service) {
        this.service = service;
    }

    /** Customer's browser returns here from the bank (Z5); 303 to the merchant's result page. */
    @GetMapping("/bank-return")
    ResponseEntity<Void> bankReturn(@RequestParam(name = "paymentId", required = false) String paymentId) {
        return ResponseEntity.status(HttpStatus.SEE_OTHER).location(service.bankReturn(paymentId)).build();
    }

    @GetMapping("/{token}")
    CheckoutView view(@PathVariable String token) {
        return service.view(token);
    }

    @PostMapping("/{token}/method")
    SelectMethodResponse selectMethod(@PathVariable String token, @RequestBody SelectMethodRequest request) {
        return new SelectMethodResponse(service.selectMethod(token, request == null ? null : request.methodCode()));
    }
}
