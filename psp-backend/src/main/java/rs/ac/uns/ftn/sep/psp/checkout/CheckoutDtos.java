package rs.ac.uns.ftn.sep.psp.checkout;

import java.math.BigDecimal;
import java.util.List;

/** Public checkout API used by the PSP payment page (psp-frontend /pay/:token). */
public final class CheckoutDtos {

    private CheckoutDtos() {
    }

    public record CheckoutView(String merchantName, String merchantOrderId, BigDecimal amount, String currency,
            String expiresAt, String status, String selectedMethod, List<MethodView> methods) {
    }

    public record MethodView(String code, String name) {
    }

    public record SelectMethodRequest(String methodCode) {
    }

    public record SelectMethodResponse(String redirectUrl) {
    }
}
