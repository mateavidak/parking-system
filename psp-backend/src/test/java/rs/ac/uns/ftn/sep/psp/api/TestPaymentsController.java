package rs.ac.uns.ftn.sep.psp.api;

import java.util.Map;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import rs.ac.uns.ftn.sep.psp.security.MerchantPrincipal;

/** Test-only endpoint behind {@code MerchantApiAuthenticationFilter}. */
@RestController
class TestPaymentsController {

    @GetMapping("/api/v1/payments/test")
    Map<String, Object> get(@AuthenticationPrincipal MerchantPrincipal merchant) {
        return Map.of("merchantCode", merchant.merchantCode(), "merchantId", merchant.merchantId().toString());
    }

    @PostMapping("/api/v1/payments/test")
    Map<String, Object> post(@AuthenticationPrincipal MerchantPrincipal merchant, @RequestBody Map<String, Object> body) {
        return Map.of("merchantCode", merchant.merchantCode(), "echo", body);
    }
}
