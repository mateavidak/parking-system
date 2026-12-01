package rs.ac.uns.ftn.sep.psp.repository;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import rs.ac.uns.ftn.sep.psp.domain.PasswordHistory;

public interface PasswordHistoryRepository extends JpaRepository<PasswordHistory, UUID> {

    /** Previous passwords of a user, newest first. */
    List<PasswordHistory> findAllByUserIdOrderByCreatedAtDesc(UUID userId);
}
