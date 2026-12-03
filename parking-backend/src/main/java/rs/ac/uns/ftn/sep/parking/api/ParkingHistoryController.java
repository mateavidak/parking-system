package rs.ac.uns.ftn.sep.parking.api;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/parking")
public class ParkingHistoryController {
    private final JdbcTemplate jdbc;
    public ParkingHistoryController(JdbcTemplate jdbc) { this.jdbc=jdbc; }
    public record SessionView(UUID id, String plateNumber, String zone, String location, Instant startTime,
        Instant endTime, String status, BigDecimal amount, String currency) {}
    public record HistoryView(UUID id, String plateNumber, String zone, String location, Instant createdAt,
        int durationMinutes, BigDecimal amount, String currency, String status, String paymentMethod,
        boolean manualReviewRequired, UUID sessionId, Instant startTime, Instant endTime, String sessionStatus) {}
    @GetMapping("/sessions/active")
    @Transactional
    public List<SessionView> active(@AuthenticationPrincipal Jwt jwt) {
        UUID user=UUID.fromString(jwt.getSubject());
        jdbc.update("update parking_session set status='EXPIRED',updated_at=now(),version=version+1 where user_id=? and status='ACTIVE' and end_time<=now()",user);
        return jdbc.query("select s.id,s.plate_number,z.name,l.name,s.start_time,s.end_time,s.status,o.amount,o.currency from parking_session s join parking_zone z on z.id=s.zone_id left join parking_location l on l.id=s.location_id join parking_order o on o.session_id=s.id and o.type='INITIAL' where s.user_id=? and s.status='ACTIVE' and s.end_time>now() order by s.end_time",(r,n)->new SessionView(r.getObject(1,UUID.class),r.getString(2),r.getString(3),r.getString(4),r.getTimestamp(5).toInstant(),r.getTimestamp(6).toInstant(),r.getString(7),r.getBigDecimal(8),r.getString(9).trim()),user);
    }
    @GetMapping("/history")
    public List<HistoryView> history(@AuthenticationPrincipal Jwt jwt) {
        UUID user=UUID.fromString(jwt.getSubject());
        return jdbc.query("select o.id,v.plate_number,z.name,l.name,o.created_at,o.duration_minutes,o.amount,o.currency,o.status,o.payment_method,o.manual_review_required,s.id,s.start_time,s.end_time,case when s.status='ACTIVE' and s.end_time<=now() then 'EXPIRED' else s.status end from parking_order o join vehicle v on v.id=o.vehicle_id join parking_zone z on z.id=o.zone_id left join parking_location l on l.id=o.location_id left join parking_session s on s.id=o.session_id where o.user_id=? order by o.created_at desc",(r,n)->new HistoryView(r.getObject(1,UUID.class),r.getString(2),r.getString(3),r.getString(4),r.getTimestamp(5).toInstant(),r.getInt(6),r.getBigDecimal(7),r.getString(8).trim(),r.getString(9),r.getString(10),r.getBoolean(11),r.getObject(12,UUID.class),r.getTimestamp(13)==null?null:r.getTimestamp(13).toInstant(),r.getTimestamp(14)==null?null:r.getTimestamp(14).toInstant(),r.getString(15)),user);
    }
}
