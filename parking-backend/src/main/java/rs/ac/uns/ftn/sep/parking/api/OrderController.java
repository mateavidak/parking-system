package rs.ac.uns.ftn.sep.parking.api;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import rs.ac.uns.ftn.sep.parking.service.AuditService;

@RestController
@RequestMapping("/api/v1/parking/orders")
public class OrderController {
    private final JdbcTemplate jdbc;
    private final QuoteController quotes;
    private final AuditService audit;
    private final rs.ac.uns.ftn.sep.parking.service.PaymentInitiationService payments;
    public OrderController(JdbcTemplate jdbc, QuoteController quotes, AuditService audit, rs.ac.uns.ftn.sep.parking.service.PaymentInitiationService payments) {
        this.jdbc = jdbc; this.quotes = quotes; this.audit = audit; this.payments=payments;
    }
    public record CreateOrder(@NotNull UUID requestId, @NotNull UUID vehicleId, @NotNull UUID zoneId,
        UUID locationId, @Min(1) int durationMinutes, @NotNull BigDecimal confirmedAmount, @NotNull String confirmedCurrency) {}
    public record OrderView(UUID id, UUID merchantOrderId, UUID vehicleId, UUID zoneId, UUID locationId,
        int durationMinutes, BigDecimal amount, String currency, String status, UUID sessionId, boolean manualReviewRequired) {}
    private static final String SELECT = "select id,merchant_order_id,vehicle_id,zone_id,location_id,duration_minutes,amount,currency,status,session_id,manual_review_required from parking_order ";
    private static OrderView map(java.sql.ResultSet r, int n) throws java.sql.SQLException {
        return new OrderView(r.getObject(1,UUID.class),r.getObject(2,UUID.class),r.getObject(3,UUID.class),
            r.getObject(4,UUID.class),r.getObject(5,UUID.class),r.getInt(6),r.getBigDecimal(7),r.getString(8).trim(),
            r.getString(9),r.getObject(10,UUID.class),r.getBoolean(11));
    }
    @PostMapping
    @Transactional
    public ResponseEntity<OrderView> create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreateOrder request) {
        UUID user = UUID.fromString(jwt.getSubject());
        if (jdbc.query("select id from app_user where id=? for update", (r,n)->r.getObject(1,UUID.class), user).isEmpty())
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Korisnik nije pronađen");
        List<UUID> locked = jdbc.query("select id from vehicle where id=? and user_id=? for update", (r,n)->r.getObject(1,UUID.class), request.vehicleId(), user);
        if (locked.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Vozilo nije pronađeno");
        List<OrderView> existing = jdbc.query(SELECT + "where user_id=? and request_id=?", OrderController::map, user, request.requestId());
        if (!existing.isEmpty()) {
            OrderView order = existing.getFirst();
            if (!order.vehicleId().equals(request.vehicleId()) || !order.zoneId().equals(request.zoneId()) ||
                !java.util.Objects.equals(order.locationId(),request.locationId()) || order.durationMinutes()!=request.durationMinutes() ||
                order.amount().compareTo(request.confirmedAmount())!=0 || !order.currency().equals(request.confirmedCurrency()))
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Identifikator zahteva je već upotrebljen za drugu kupovinu");
            return ResponseEntity.ok(order);
        }
        Boolean busy = jdbc.queryForObject("select exists(select 1 from parking_order where vehicle_id=? and (status in ('CREATED','PAYMENT_PENDING') or manual_review_required=true)) or exists(select 1 from parking_session where vehicle_id=? and status='ACTIVE' and end_time>now())", Boolean.class, request.vehicleId(), request.vehicleId());
        if (Boolean.TRUE.equals(busy)) throw new ResponseStatusException(HttpStatus.CONFLICT, "Za ovo vozilo već postoji aktivna sesija ili nezavršen nalog");
        var quote = quotes.calculate(user, new QuoteController.QuoteRequest(request.vehicleId(), request.zoneId(), request.locationId(), request.durationMinutes()), Instant.now());
        if (quote.amount().compareTo(request.confirmedAmount())!=0 || !quote.currency().equals(request.confirmedCurrency()))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Cena se promenila. Ponovo obračunajte i potvrdite cenu");
        UUID id=UUID.randomUUID(), merchant=UUID.randomUUID();
        jdbc.update("insert into parking_order (id,merchant_order_id,user_id,vehicle_id,zone_id,location_id,type,duration_minutes,amount,currency,status,created_at,updated_at,request_id) values (?,?,?,?,?,?,'INITIAL',?,?,?,'CREATED',now(),now(),?)", id,merchant,user,request.vehicleId(),request.zoneId(),request.locationId(),request.durationMinutes(),quote.amount(),quote.currency(),request.requestId());
        audit.record(user.toString(), "ORDER_CREATED", "parking_order", id.toString(), true, null);
        return ResponseEntity.status(HttpStatus.CREATED).body(jdbc.queryForObject(SELECT+"where id=?", OrderController::map, id));
    }
    @GetMapping("/{orderId}")
    public OrderView get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID orderId) {
        List<OrderView> orders=jdbc.query(SELECT+"where id=? and user_id=?", OrderController::map, orderId, UUID.fromString(jwt.getSubject()));
        if (orders.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Nalog nije pronađen");
        return orders.getFirst();
    }
    @PostMapping("/{orderId}/payment")
    public rs.ac.uns.ftn.sep.parking.service.PaymentInitiationService.PaymentLink pay(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID orderId) {
        return payments.initiate(UUID.fromString(jwt.getSubject()),orderId);
    }
    @GetMapping("/by-merchant/{merchantOrderId}")
    public OrderView getByMerchant(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID merchantOrderId) {
        var orders=jdbc.query(SELECT+"where merchant_order_id=? and user_id=?", OrderController::map, merchantOrderId, UUID.fromString(jwt.getSubject()));
        if (orders.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Nalog nije pronađen");
        return orders.getFirst();
    }
}
