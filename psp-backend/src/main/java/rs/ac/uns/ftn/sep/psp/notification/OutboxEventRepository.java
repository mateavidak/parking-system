package rs.ac.uns.ftn.sep.psp.notification;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, UUID> {

    /**
     * Due PENDING events, locked with FOR UPDATE SKIP LOCKED: several PSP instances never pick the
     * same event at the same time.
     */
    @Query(value = """
            SELECT * FROM outbox_event
             WHERE status = 'PENDING' AND next_attempt_at <= :now
             ORDER BY next_attempt_at
             LIMIT :limit
             FOR UPDATE SKIP LOCKED""", nativeQuery = true)
    List<OutboxEvent> lockDue(@Param("now") Instant now, @Param("limit") int limit);

    List<OutboxEvent> findAllByAggregateIdOrderByCreatedAt(UUID aggregateId);
}
