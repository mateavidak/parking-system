package rs.ac.uns.ftn.sep.bank.web;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Clock;
import java.util.Base64;
import java.util.Map;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.qrcode.QRCodeWriter;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.ModelAndView;

import rs.ac.uns.ftn.sep.bank.config.PspProperties;
import rs.ac.uns.ftn.sep.bank.domain.PaymentRequest;
import rs.ac.uns.ftn.sep.bank.domain.PaymentRequestStatus;
import rs.ac.uns.ftn.sep.bank.domain.PaymentRequestType;
import rs.ac.uns.ftn.sep.bank.repository.BankMerchantRepository;
import rs.ac.uns.ftn.sep.bank.repository.PaymentRequestRepository;
import rs.ac.uns.ftn.sep.bank.repository.QrPaymentRepository;

@Controller
@RequestMapping("/pay/qr")
public class QrPaymentPage {
    private final PaymentRequestRepository requests;
    private final QrPaymentRepository payments;
    private final BankMerchantRepository merchants;
    private final PspProperties psp;
    private final Clock clock;

    public QrPaymentPage(PaymentRequestRepository requests, QrPaymentRepository payments,
            BankMerchantRepository merchants, PspProperties psp, Clock clock) {
        this.requests = requests;
        this.payments = payments;
        this.merchants = merchants;
        this.psp = psp;
        this.clock = clock;
    }

    @GetMapping("/{paymentId}")
    public ModelAndView page(@PathVariable String paymentId) throws WriterException, IOException {
        PaymentRequest request = find(paymentId);
        String returnUrl = psp.bankReturnUrl() + "?paymentId=" + request.getPaymentId();
        if (finished(request)) {
            return new ModelAndView("pay-done", Map.of("returnUrl", returnUrl));
        }
        var qr = payments.findByPaymentRequestId(request.getId()).orElseThrow();
        var matrix = new QRCodeWriter().encode(qr.getPayload(), BarcodeFormat.QR_CODE, 300, 300,
                Map.of(EncodeHintType.CHARACTER_SET, "UTF-8"));
        var image = new ByteArrayOutputStream();
        MatrixToImageWriter.writeToStream(matrix, "PNG", image);
        return new ModelAndView("pay-qr", Map.of(
                "statusUrl", "/pay/qr/" + request.getPaymentId() + "/status",
                "qrImage", "data:image/png;base64," + Base64.getEncoder().encodeToString(image.toByteArray()),
                "amount", qr.getAmountRsd(), "returnUrl", returnUrl,
                "recipient", merchants.findById(request.getBankMerchantId()).orElseThrow().getName(),
                "expiresAt", request.getExpiresAt().toString()));
    }

    @GetMapping("/{paymentId}/status")
    @ResponseBody
    public Map<String, Boolean> status(@PathVariable String paymentId) {
        return Map.of("finished", finished(find(paymentId)));
    }

    private boolean finished(PaymentRequest request) {
        return request.getStatus() != PaymentRequestStatus.CREATED || request.isExpiredAt(clock.instant());
    }

    private PaymentRequest find(String paymentId) {
        return requests.findByPaymentId(paymentId)
                .filter(request -> request.getType() == PaymentRequestType.QR)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "QR nalog nije pronađen"));
    }
}
