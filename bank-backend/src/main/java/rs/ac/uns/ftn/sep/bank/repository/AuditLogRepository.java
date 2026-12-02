package rs.ac.uns.ftn.sep.bank.repository;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import rs.ac.uns.ftn.sep.bank.domain.AuditLog;

public interface AuditLogRepository extends JpaRepository<AuditLog, UUID> {
}
