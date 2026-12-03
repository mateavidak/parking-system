package rs.ac.uns.ftn.sep.parking.service;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class AuditService {
    private final JdbcTemplate jdbc;
    public AuditService(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    public void record(String actor, String action, String entityType, String entityId, boolean success, String details) {
        jdbc.update("insert into audit_log (id, created_at, actor, action, entity_type, entity_id, outcome, details) values (?,?,?,?,?,?,?,?)",
            UUID.randomUUID(), Timestamp.from(Instant.now()), actor, action, entityType, entityId, success ? "SUCCESS" : "FAILURE", details);
    }
}
