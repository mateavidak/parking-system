package rs.ac.uns.ftn.sep.bank.api;

import java.security.Principal;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import rs.ac.uns.ftn.sep.bank.payment.QrPaymentService;

@RestController
@RequestMapping("/mobile/v1")
public class MobilePaymentController {
    private final QrPaymentService payments;

    public MobilePaymentController(QrPaymentService payments) {
        this.payments = payments;
    }

    @GetMapping("/me")
    public Customer me(Principal principal) {
        var account = payments.payer(principal.getName());
        return new Customer(account.getOwnerName(), account.getCurrency());
    }

    @PostMapping("/qr/preview")
    public QrPaymentService.Preview preview(@RequestBody Scan scan) {
        return payments.preview(scan.payload());
    }

    @PostMapping("/qr/pay")
    public QrPaymentService.Receipt pay(Principal principal, @RequestBody Scan scan) {
        return payments.pay(principal.getName(), scan.payload());
    }

    @PostMapping("/qr/cancel")
    public QrPaymentService.Receipt cancel(Principal principal, @RequestBody Scan scan) {
        return payments.cancel(principal.getName(), scan.payload());
    }

    public record Scan(String payload) {
    }

    public record Customer(String name, String currency) {
    }
}
