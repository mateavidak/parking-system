package rs.ac.uns.ftn.sep.parking.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import rs.ac.uns.ftn.sep.parking.integration.PaymentResult;

@Service
public class PaymentResultService {
    private final JdbcTemplate jdbc;
    private final AuditService audit;
    public PaymentResultService(JdbcTemplate jdbc, AuditService audit) { this.jdbc=jdbc; this.audit=audit; }
    record Order(UUID id, UUID user, UUID vehicle, UUID zone, UUID location, UUID transaction,
                 UUID session, int duration, BigDecimal amount, String currency, String status, boolean review, Instant createdAt) {}

    @Transactional
    public void apply(PaymentResult result, boolean statusQuery) {
        UUID merchant = uuid(result.merchantOrderId());
        UUID transaction = uuid(result.pspTransactionId());
        List<UUID> vehicles = jdbc.query("select vehicle_id from parking_order where merchant_order_id=?", (r,n)->r.getObject(1,UUID.class), merchant);
        if (vehicles.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Nalog nije pronađen");
        jdbc.queryForObject("select id from vehicle where id=? for update", UUID.class, vehicles.getFirst());
        List<Order> orders = jdbc.query("select id,user_id,vehicle_id,zone_id,location_id,psp_transaction_id,session_id,duration_minutes,amount,currency,status,manual_review_required,created_at from parking_order where merchant_order_id=? for update", (r,n)->new Order(r.getObject(1,UUID.class),r.getObject(2,UUID.class),r.getObject(3,UUID.class),r.getObject(4,UUID.class),r.getObject(5,UUID.class),r.getObject(6,UUID.class),r.getObject(7,UUID.class),r.getInt(8),r.getBigDecimal(9),r.getString(10).trim(),r.getString(11),r.getBoolean(12),r.getTimestamp(13).toInstant()), merchant);
        if (orders.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Nalog nije pronađen");
        Order o=orders.getFirst();
        if (result.amount()==null || o.amount.compareTo(result.amount())!=0 || !o.currency.equals(result.currency()) ||
                (o.transaction!=null && !o.transaction.equals(transaction)) || (o.transaction==null && !statusQuery))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Podaci o plaćanju se ne podudaraju");
        if (result.status()==null || !List.of("CREATED","PENDING","SUCCESS","FAILED","ERROR","EXPIRED","REFUNDED").contains(result.status()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nepoznat status plaćanja");
        if ("REFUNDED".equals(result.status()) && "PAID".equals(o.status)) {
            jdbc.update("update parking_order set status='REFUNDED',updated_at=now(),version=version+1 where id=?",o.id);
            audit.record("PSP", "PAYMENT_STATUS", "parking_order", o.id.toString(), true, "REFUNDED");
            return;
        }
        if (o.session!=null || o.review || "PAID".equals(o.status) || "REFUNDED".equals(o.status)) return;
        if (List.of("FAILED", "EXPIRED").contains(o.status) && !"SUCCESS".equals(result.status())) return;
        if ("SUCCESS".equals(result.status())) {
            boolean occupied = Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from parking_session where vehicle_id=? and status='ACTIVE' and end_time>now())", Boolean.class, o.vehicle));
            if (occupied) {
                jdbc.update("update parking_order set status='PAID',psp_transaction_id=?,payment_method=?,global_transaction_id=?,manual_review_required=true,next_reconciliation_at=null,reconciliation_lease_until=null,updated_at=now(),version=version+1 where id=?", transaction,result.paymentMethod(),result.globalTransactionId(),o.id);
                audit.record("PSP", "PAYMENT_REQUIRES_REVIEW", "parking_order", o.id.toString(), false, "Uspešno plaćanje bez aktivacije: vozilo ima aktivnu sesiju");
                return;
            }
            Instant start=Instant.now(), end=start.plusSeconds(o.duration*60L);
            UUID session=UUID.randomUUID();
            var startTimestamp=java.sql.Timestamp.from(start); var endTimestamp=java.sql.Timestamp.from(end);
            jdbc.update("insert into parking_session (id,user_id,vehicle_id,plate_number,zone_id,location_id,start_time,end_time,status,extension_count,created_at,updated_at) select ?,?,?,plate_number,?,?,?,?,'ACTIVE',0,?,? from vehicle where id=?", session,o.user,o.vehicle,o.zone,o.location,startTimestamp,endTimestamp,startTimestamp,startTimestamp,o.vehicle);
            jdbc.update("insert into notification (id,session_id,user_id,scheduled_at,status,created_at,updated_at) select ?,?,?,cast(? as timestamptz) - notification_minutes_before * interval '1 minute','SCHEDULED',?,? from app_user where id=?", UUID.randomUUID(),session,o.user,endTimestamp,startTimestamp,startTimestamp,o.user);
            jdbc.update("update parking_order set status='PAID',session_id=?,psp_transaction_id=?,payment_method=?,global_transaction_id=?,next_reconciliation_at=null,reconciliation_lease_until=null,updated_at=now(),version=version+1 where id=?", session,transaction,result.paymentMethod(),result.globalTransactionId(),o.id);
            audit.record("PSP", "SESSION_ACTIVATED", "parking_order", o.id.toString(), true, "Plaćanje potvrđeno");
            var endOfCharging = jdbc.queryForObject("select charging_end_time from zone_rule where zone_id=?", java.time.LocalTime.class, o.zone);
            var belgrade = java.time.ZoneId.of("Europe/Belgrade");
            var originalEnd = o.createdAt.atZone(belgrade).toLocalDate().atTime(endOfCharging).atZone(belgrade).toInstant();
            if (!start.isBefore(originalEnd))
                audit.record("PSP", "LATE_PAYMENT_ACTIVATION", "parking_order", o.id.toString(), true, "Potvrda nakon kraja naplate");
        } else if (List.of("FAILED","ERROR","EXPIRED").contains(result.status())) {
            String target="EXPIRED".equals(result.status()) ? "EXPIRED" : "FAILED";
            jdbc.update("update parking_order set status=?,psp_transaction_id=?,payment_method=?,global_transaction_id=?,next_reconciliation_at=null,reconciliation_lease_until=null,updated_at=now(),version=version+1 where id=?", target,transaction,result.paymentMethod(),result.globalTransactionId(),o.id);
            audit.record("PSP", "PAYMENT_STATUS", "parking_order", o.id.toString(), true, target);
        } else if ("CREATED".equals(result.status()) || "PENDING".equals(result.status())) {
            if (!List.of("FAILED","EXPIRED").contains(o.status))
                jdbc.update("update parking_order set status='PAYMENT_PENDING',psp_transaction_id=?,next_reconciliation_at=now()+interval '60 seconds',reconciliation_lease_until=null,updated_at=now(),version=version+1 where id=?", transaction,o.id);
        }
    }
    private static UUID uuid(String value) {
        try { return UUID.fromString(value); }
        catch (RuntimeException ex) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Neispravan identifikator plaćanja"); }
    }
}
