package rs.ac.uns.ftn.sep.parking.service;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.server.ResponseStatusException;
import rs.ac.uns.ftn.sep.parking.integration.PspClient;

@Service
public class PaymentInitiationService {
    private final JdbcTemplate jdbc; private final TransactionTemplate tx; private final PspClient psp;
    private final PaymentResultService results; private final AuditService audit; private final URI frontend;
    public PaymentInitiationService(JdbcTemplate jdbc, TransactionTemplate tx, PspClient psp, PaymentResultService results,
            AuditService audit, @Value("${app.services.psp-frontend-url}") String frontend) {
        this.jdbc=jdbc; this.tx=tx; this.psp=psp; this.results=results; this.audit=audit; this.frontend=URI.create(frontend);
    }
    public record PaymentLink(String paymentUrl, Instant expiresAt) {}
    record Attempt(UUID id, UUID merchant, BigDecimal amount, String currency, Instant created, boolean previouslyAttempted) {}
    public PaymentLink initiate(UUID user, UUID orderId) {
        Attempt attempt=tx.execute(status -> {
            List<Attempt> entries=jdbc.query("select id,merchant_order_id,amount,currency,created_at,payment_attempted_at is not null from parking_order where id=? and user_id=? and status in ('CREATED','PAYMENT_PENDING') and (reconciliation_lease_until is null or reconciliation_lease_until < now()) for update", (r,n)->new Attempt(r.getObject(1,UUID.class),r.getObject(2,UUID.class),r.getBigDecimal(3),r.getString(4).trim(),r.getTimestamp(5).toInstant(),r.getBoolean(6)),orderId,user);
            if(entries.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT,"Plaćanje nije dostupno ili je provera u toku");
            Attempt found=entries.getFirst();
            jdbc.update("update parking_order set payment_attempted_at=coalesce(payment_attempted_at,now()),next_reconciliation_at=now()+interval '60 seconds',reconciliation_lease_until=now()+interval '30 seconds',updated_at=now(),version=version+1 where id=?",orderId);
            audit.record(user.toString(),"PAYMENT_INITIATION_STARTED","parking_order",orderId.toString(),true,null);
            return found;
        });
        try {
            if (attempt.previouslyAttempted) {
                try {
                    var current=psp.status(attempt.merchant);
                    if (current==null) throw new IllegalStateException("Empty PSP status");
                    if (!attempt.merchant.toString().equals(current.merchantOrderId()) || current.amount()==null ||
                        attempt.amount.compareTo(current.amount())!=0 || !attempt.currency.equals(current.currency()))
                        throw new IllegalStateException("PSP status mismatch");
                    if (!"CREATED".equals(current.status())) {
                        results.apply(current.result(),true);
                        throw new ResponseStatusException(HttpStatus.CONFLICT,"Plaćanje je već započeto; proverite status naloga");
                    }
                } catch (HttpClientErrorException.NotFound ex) { /* No transaction: reuse the same merchant order ID. */ }
            }
            var response=psp.initiate(attempt.amount,attempt.currency,attempt.merchant,attempt.created);
            if(response==null) throw new IllegalStateException("Empty PSP response");
            UUID transaction=UUID.fromString(response.pspTransactionId());
            URI url=URI.create(response.paymentUrl()); Instant expires=Instant.parse(response.expiresAt());
            if (!"https".equalsIgnoreCase(url.getScheme()) || !java.util.Objects.equals(frontend.getHost(),url.getHost()) || frontend.getPort()!=url.getPort() || url.getUserInfo()!=null || !url.getPath().startsWith("/pay/") || !expires.isAfter(Instant.now()))
                throw new IllegalStateException("Invalid PSP response");
            tx.executeWithoutResult(status -> {
                int changed=jdbc.update("update parking_order set status='PAYMENT_PENDING',psp_transaction_id=?,reconciliation_lease_until=null,next_reconciliation_at=now()+interval '60 seconds',updated_at=now(),version=version+1 where id=? and status in ('CREATED','PAYMENT_PENDING') and (psp_transaction_id is null or psp_transaction_id=?)",transaction,orderId,transaction);
                if (changed != 1) throw new ResponseStatusException(HttpStatus.CONFLICT,"Status naloga je promenjen");
                audit.record(user.toString(),"PAYMENT_INITIALIZED","parking_order",orderId.toString(),true,null);
            });
            return new PaymentLink(url.toString(),expires);
        } catch (ResponseStatusException ex) { throw ex; }
        catch (RuntimeException ex) {
            audit.record(user.toString(),"PAYMENT_INTEGRATION_ERROR","parking_order",orderId.toString(),false,"Nije potvrđen odgovor PSP-a");
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Status plaćanja se proverava. Pokušajte kasnije.");
        }
    }
}
