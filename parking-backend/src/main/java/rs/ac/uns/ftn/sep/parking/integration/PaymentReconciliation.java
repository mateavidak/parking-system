package rs.ac.uns.ftn.sep.parking.integration;

import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.support.TransactionTemplate;
import rs.ac.uns.ftn.sep.parking.service.AuditService;
import rs.ac.uns.ftn.sep.parking.service.PaymentResultService;

@Configuration
@EnableScheduling
public class PaymentReconciliation {
    private final JdbcTemplate jdbc; private final TransactionTemplate tx; private final PspClient psp;
    private final PaymentResultService results; private final AuditService audit;
    public PaymentReconciliation(JdbcTemplate jdbc, TransactionTemplate tx, PspClient psp, PaymentResultService results, AuditService audit) {
        this.jdbc=jdbc; this.tx=tx; this.psp=psp; this.results=results; this.audit=audit;
    }
    record Pending(UUID id, UUID merchant) {}
    @Scheduled(fixedDelayString="${PARKING_RECONCILE_DELAY_MS:60000}")
    public void reconcile() {
        List<Pending> batch=tx.execute(status -> {
            var pending=jdbc.query("select id,merchant_order_id from parking_order where status in ('CREATED','PAYMENT_PENDING') and payment_attempted_at is not null and next_reconciliation_at<=now() and (reconciliation_lease_until is null or reconciliation_lease_until<now()) order by next_reconciliation_at limit 1 for update skip locked", (r,n)->new Pending(r.getObject(1,UUID.class),r.getObject(2,UUID.class)));
            for (var row:pending) jdbc.update("update parking_order set reconciliation_lease_until=now()+interval '30 seconds',next_reconciliation_at=now()+interval '2 minutes' where id=?",row.id);
            return pending;
        });
        if (batch==null) return;
        for (var row:batch) {
            try {
                var response=psp.status(row.merchant);
                if (response==null || !row.merchant.toString().equals(response.merchantOrderId())) throw new IllegalStateException("Invalid status");
                results.apply(response.result(),true);
            } catch (RuntimeException ex) {
                audit.record("SYSTEM","PAYMENT_RECONCILIATION_ERROR","parking_order",row.id.toString(),false,"Provera statusa nije uspela");
            }
        }
    }
}
