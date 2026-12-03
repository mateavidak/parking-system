package rs.ac.uns.ftn.sep.parking.api;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/zones")
public class ZoneController {
    private final JdbcTemplate jdbc;
    public ZoneController(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    public record TariffView(BigDecimal pricePerHour, String currency, LocalTime validFrom, LocalTime validTo) {}
    public record RuleView(int minimumMinutes, int maximumMinutes, int billingUnitMinutes, LocalTime chargingStart,
            LocalTime chargingEnd, String chargingDays, boolean extensionAllowed, int maxExtensions) {}
    public record ZoneView(UUID id, String code, String name, String description, String currency, RuleView rule,
            List<TariffView> tariffs) {}
    public record LocationView(UUID id, String name, String address) {}

    @GetMapping
    public List<ZoneView> list() {
        return jdbc.query("select z.id,z.code,z.name,z.description,z.currency,r.min_duration_minutes,r.max_duration_minutes,r.billing_unit_minutes,r.charging_start_time,r.charging_end_time,r.charging_days,r.extension_allowed,r.max_extensions from parking_zone z join zone_rule r on r.zone_id=z.id where z.active = true order by z.code",
            (rs, row) -> {
                UUID id = rs.getObject("id", UUID.class);
                var rule = new RuleView(rs.getInt("min_duration_minutes"), rs.getInt("max_duration_minutes"),
                    rs.getInt("billing_unit_minutes"), rs.getObject("charging_start_time", LocalTime.class),
                    rs.getObject("charging_end_time", LocalTime.class), rs.getString("charging_days"),
                    rs.getBoolean("extension_allowed"), rs.getInt("max_extensions"));
                var tariffs = jdbc.query("select price_per_hour,currency,valid_from_time,valid_to_time from tariff where zone_id=? order by valid_from_time",
                    (t, n) -> new TariffView(t.getBigDecimal(1), t.getString(2).trim(), t.getObject(3, LocalTime.class), t.getObject(4, LocalTime.class)), id);
                return new ZoneView(id, rs.getString("code"), rs.getString("name"), rs.getString("description"), rs.getString("currency").trim(), rule, tariffs);
            });
    }
    @GetMapping("/{zoneId}/locations")
    public List<LocationView> locations(@PathVariable UUID zoneId) {
        Boolean exists = jdbc.queryForObject("select exists(select 1 from parking_zone where id=? and active=true)", Boolean.class, zoneId);
        if (!Boolean.TRUE.equals(exists)) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Zona nije dostupna");
        return jdbc.query("select id,name,address from parking_location where zone_id=? and active=true order by name",
            (rs, row) -> new LocationView(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)), zoneId);
    }
}
