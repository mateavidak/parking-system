package rs.ac.uns.ftn.sep.parking.api;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.*;
import java.time.format.TextStyle;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/parking/quotes")
public class QuoteController {
    private final JdbcTemplate jdbc;
    public QuoteController(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    public record QuoteRequest(@NotNull UUID vehicleId, @NotNull UUID zoneId, UUID locationId, @Min(1) int durationMinutes) {}
    public record QuoteView(BigDecimal amount, String currency, int durationMinutes) {}
    record Rule(String currency, int min, int max, int unit, LocalTime start, LocalTime end, String days) {}
    record Tariff(BigDecimal hourly, String currency, LocalTime from, LocalTime to) {}

    @PostMapping
    public QuoteView quote(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody QuoteRequest input) {
        return calculate(UUID.fromString(jwt.getSubject()), input, Instant.now());
    }
    public QuoteView calculate(UUID userId, QuoteRequest input, Instant now) {
        if (!Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from vehicle where id=? and user_id=?)", Boolean.class, input.vehicleId(), userId)))
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Vozilo nije pronađeno");
        List<Rule> rules = jdbc.query("select z.currency,r.min_duration_minutes,r.max_duration_minutes,r.billing_unit_minutes,r.charging_start_time,r.charging_end_time,r.charging_days from parking_zone z join zone_rule r on r.zone_id=z.id where z.id=? and z.active=true",
            (r,n) -> new Rule(r.getString(1).trim(),r.getInt(2),r.getInt(3),r.getInt(4),r.getObject(5,LocalTime.class),r.getObject(6,LocalTime.class),r.getString(7)), input.zoneId());
        if (rules.size() != 1) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Zona nije dostupna");
        if (input.locationId() != null && !Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from parking_location where id=? and zone_id=? and active=true)", Boolean.class, input.locationId(), input.zoneId())))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Lokacija nije dostupna za izabranu zonu");
        Rule rule = rules.getFirst();
        if (rule.unit <= 0 || input.durationMinutes() < rule.min || input.durationMinutes() > rule.max || input.durationMinutes() % rule.unit != 0)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Trajanje nije dozvoljeno u izabranoj zoni");
        ZonedDateTime local = now.atZone(ZoneId.of("Europe/Belgrade"));
        ZonedDateTime end = local.plusMinutes(input.durationMinutes());
        if (!isChargingDay(rule.days, local.getDayOfWeek()) || !local.toLocalDate().equals(end.toLocalDate()) ||
                local.toLocalTime().isBefore(rule.start) || !local.toLocalTime().isBefore(rule.end) || end.toLocalTime().isAfter(rule.end))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Izabrano trajanje nije u vremenu naplate");
        List<Tariff> tariffs = jdbc.query("select price_per_hour,currency,valid_from_time,valid_to_time from tariff where zone_id=?",
            (r,n) -> new Tariff(r.getBigDecimal(1),r.getString(2).trim(),r.getObject(3,LocalTime.class),r.getObject(4,LocalTime.class)), input.zoneId());
        List<Tariff> overlapping = tariffs.stream().filter(t -> t.from.isBefore(end.toLocalTime()) && t.to.isAfter(local.toLocalTime())).toList();
        List<Tariff> applicable = overlapping.stream().filter(t -> !local.toLocalTime().isBefore(t.from) && !end.toLocalTime().isAfter(t.to) && t.currency.equals(rule.currency)).toList();
        if (overlapping.size() != 1 || applicable.size() != 1) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nije dostupna jedinstvena tarifa za celo trajanje");
        BigDecimal amount = applicable.getFirst().hourly.multiply(BigDecimal.valueOf(input.durationMinutes())).divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP);
        return new QuoteView(amount, rule.currency, input.durationMinutes());
    }
    private static boolean isChargingDay(String value, DayOfWeek day) {
        String[] range = value.toUpperCase(Locale.ROOT).split("-", -1);
        if (range.length != 2) return false;
        int start = dayNumber(range[0]); int end = dayNumber(range[1]); int today = day.getValue();
        return start > 0 && end > 0 && (start <= end ? today >= start && today <= end : today >= start || today <= end);
    }
    private static int dayNumber(String value) {
        for (DayOfWeek day : DayOfWeek.values()) if (day.getDisplayName(TextStyle.SHORT, Locale.ENGLISH).toUpperCase(Locale.ROOT).equals(value.trim())) return day.getValue();
        return -1;
    }
}
