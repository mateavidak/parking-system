package rs.ac.uns.ftn.sep.bank.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import rs.ac.uns.ftn.sep.bank.config.CorrelationIdFilter;
import rs.ac.uns.ftn.sep.bank.domain.AuditLog;
import rs.ac.uns.ftn.sep.bank.domain.AuditOutcome;
import rs.ac.uns.ftn.sep.bank.repository.AuditLogRepository;

/**
 * Writes the append-only audit log (PCI DSS 10). Every entry is stored in its own transaction,
 * so it survives a rollback of the business operation, and a failed write never breaks the
 * business operation (it is only logged). Details must never contain sensitive data.
 */
@Service
public class AuditService {

    private static final Logger log = LoggerFactory.getLogger(AuditService.class);
    private static final int SHORT_COLUMN = 100;
    private static final int DETAILS_MAX = 2000;

    private final AuditLogRepository repository;
    private final TransactionTemplate transactionTemplate;

    public AuditService(AuditLogRepository repository, PlatformTransactionManager transactionManager) {
        this.repository = repository;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.transactionTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public void log(String actor, String action, String entityType, String entityId, AuditOutcome outcome,
            String details) {
        String correlationId = MDC.get(CorrelationIdFilter.MDC_KEY);
        try {
            AuditLog entry = new AuditLog(truncate(actor, SHORT_COLUMN), truncate(action, SHORT_COLUMN),
                    truncate(entityType, SHORT_COLUMN), truncate(entityId, SHORT_COLUMN), outcome,
                    truncate(correlationId, SHORT_COLUMN), truncate(details, DETAILS_MAX));
            transactionTemplate.executeWithoutResult(status -> repository.save(entry));
        } catch (RuntimeException ex) {
            log.error("Audit log write failed: action={} outcome={} entityType={} entityId={}",
                    action, outcome, entityType, entityId, ex);
        }
    }

    public void success(String actor, String action, String entityType, Object entityId, String details) {
        log(actor, action, entityType, entityId == null ? null : entityId.toString(), AuditOutcome.SUCCESS, details);
    }

    public void failure(String actor, String action, String entityType, Object entityId, String details) {
        log(actor, action, entityType, entityId == null ? null : entityId.toString(), AuditOutcome.FAILURE, details);
    }

    /**
     * Writes the entry in the CURRENT transaction (joins it). Used for the outcome of a business
     * transaction that holds row locks: the entry is stored atomically with the outcome and no second
     * database connection is needed (REQUIRES_NEW would need one per locked transaction).
     */
    public void successInTransaction(String actor, String action, String entityType, Object entityId,
            String details) {
        repository.save(entry(actor, action, entityType, entityId, AuditOutcome.SUCCESS, details));
    }

    public void failureInTransaction(String actor, String action, String entityType, Object entityId,
            String details) {
        repository.save(entry(actor, action, entityType, entityId, AuditOutcome.FAILURE, details));
    }

    private static AuditLog entry(String actor, String action, String entityType, Object entityId,
            AuditOutcome outcome, String details) {
        return new AuditLog(truncate(actor, SHORT_COLUMN), truncate(action, SHORT_COLUMN),
                truncate(entityType, SHORT_COLUMN), truncate(entityId == null ? null : entityId.toString(), SHORT_COLUMN),
                outcome, truncate(MDC.get(CorrelationIdFilter.MDC_KEY), SHORT_COLUMN), truncate(details, DETAILS_MAX));
    }

    private static String truncate(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }
}
