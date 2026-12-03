package rs.ac.uns.ftn.sep.parking.api;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import rs.ac.uns.ftn.sep.parking.integration.PaymentResult;
import rs.ac.uns.ftn.sep.parking.service.AuditService;
import rs.ac.uns.ftn.sep.parking.service.PaymentResultService;
import tools.jackson.databind.json.JsonMapper;

@RestController
@RequestMapping("/api/v1/payments/notifications")
public class PaymentNotificationController {
    private final String secret;
    private final JsonMapper mapper;
    private final PaymentResultService service;
    private final AuditService audit;
    public PaymentNotificationController(@Value("${PARKING_PSP_SHARED_SECRET:}") String secret, JsonMapper mapper, PaymentResultService service, AuditService audit) {
        this.secret=secret; this.mapper=mapper; this.service=service; this.audit=audit;
    }
    record Notification(String eventId, String merchantOrderId, String pspTransactionId, String status,
        String paymentMethod, String globalTransactionId, String maskedPan, BigDecimal amount, String currency, String occurredAt) {}
    @PostMapping
    public void receive(@RequestHeader(value="X-Event-Id",required=false) String event,
        @RequestHeader(value="X-Timestamp",required=false) String timestamp,
        @RequestHeader(value="X-Signature",required=false) String signature, @RequestBody byte[] body) {
        if (!valid(timestamp,signature,body) || body.length > 16384 || event==null) {
            audit.record("PSP", "WEBHOOK_REJECTED", null, null, false, "Neispravna autentifikacija");
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Neispravna potvrda plaćanja");
        }
        Notification notification;
        try { notification=mapper.readValue(body,Notification.class); }
        catch (RuntimeException ex) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Neispravna potvrda plaćanja"); }
        if (!event.equals(notification.eventId())) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Neispravan identifikator događaja");
        service.apply(new PaymentResult(notification.merchantOrderId(),notification.pspTransactionId(),notification.status(),
            notification.paymentMethod(),notification.globalTransactionId(),notification.amount(),notification.currency()),false);
        audit.record("PSP", "WEBHOOK_ACCEPTED", "parking_order", notification.merchantOrderId(), true, null);
    }
    private boolean valid(String timestamp, String signature, byte[] body) {
        if (secret.isBlank() || timestamp==null || signature==null || body.length>16384) return false;
        try {
            long seconds=Long.parseLong(timestamp);
            long now=Instant.now().getEpochSecond();
            if (seconds < now-300 || seconds > now+300) return false;
            Mac mac=Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8),"HmacSHA256"));
            mac.update((timestamp+".").getBytes(StandardCharsets.UTF_8));
            byte[] expected=mac.doFinal(body);
            byte[] actual=HexFormat.of().parseHex(signature);
            return MessageDigest.isEqual(expected,actual);
        } catch (Exception ex) { return false; }
    }
}
