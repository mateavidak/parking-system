package rs.ac.uns.ftn.sep.psp.payment;

import java.time.Instant;
import java.util.UUID;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import rs.ac.uns.ftn.sep.psp.domain.Merchant;
import rs.ac.uns.ftn.sep.psp.domain.PspTransaction;
import rs.ac.uns.ftn.sep.psp.domain.PspTransactionStatus;
import rs.ac.uns.ftn.sep.psp.notification.OutboxWriter;
import rs.ac.uns.ftn.sep.psp.repository.MerchantRepository;
import rs.ac.uns.ftn.sep.psp.service.AuditService;

/**
 * The only place where a transaction gets its final status, used by the provider callback, the status
 * query and the reconciler. In ONE DB transaction (row locked): status, provider data, masked PAN and
 * the outbox webhook. A transaction that is already final is never changed (idempotent). The status
 * is taken only from a signed provider callback or from the PSP's own query to the provider.
 */
@Component
public class StatusApplier {

    private static final Logger log = LoggerFactory.getLogger(StatusApplier.class);
    private static final Pattern MASKED_PAN = Pattern.compile("^\\d{6}\\*{2,9}\\d{4}$");

    private final PaymentTransactionRepository repository;
    private final MerchantRepository merchantRepository;
    private final OutboxWriter outboxWriter;
    private final AuditService auditService;
    private final TransactionTemplate tx;

    public StatusApplier(PaymentTransactionRepository repository, MerchantRepository merchantRepository,
            OutboxWriter outboxWriter, AuditService auditService, PlatformTransactionManager transactionManager) {
        this.repository = repository;
        this.merchantRepository = merchantRepository;
        this.outboxWriter = outboxWriter;
        this.auditService = auditService;
        this.tx = new TransactionTemplate(transactionManager);
    }

    /** Final outcome reported by a provider. */
    public record StatusUpdate(PspTransactionStatus status, String globalTransactionId, Instant acquirerTimestamp,
            String maskedPan) {

        public static StatusUpdate of(PspTransactionStatus status) {
            return new StatusUpdate(status, null, null, null);
        }
    }

    public record Result(boolean changed, PspTransactionStatus previous, PspTransactionStatus current) {
    }

    /**
     * Applies a final status. Must not be called inside another DB transaction: the audit entry is
     * written after the commit.
     */
    public Result apply(UUID transactionId, StatusUpdate update, String actor, String source) {
        if (update == null || !PaymentStatuses.isFinal(update.status())) {
            throw new IllegalArgumentException("Only a final status can be applied");
        }
        Result result = tx.execute(status -> {
            PspTransaction transaction = repository.findByIdForUpdate(transactionId).orElseThrow();
            PspTransactionStatus previous = transaction.getStatus();
            if (PaymentStatuses.isFinal(previous)) {
                return new Result(false, previous, previous);
            }
            transaction.setStatus(update.status());
            if (update.globalTransactionId() != null) {
                transaction.setGlobalTransactionId(update.globalTransactionId());
            }
            if (update.acquirerTimestamp() != null) {
                transaction.setAcquirerTimestamp(update.acquirerTimestamp());
            }
            if (update.maskedPan() != null) {
                if (MASKED_PAN.matcher(update.maskedPan()).matches()) {
                    transaction.setMaskedPan(update.maskedPan());
                } else {
                    log.warn("Ignoring card number of transaction {}: it is not masked", transactionId);
                }
            }
            repository.saveAndFlush(transaction);
            Merchant merchant = merchantRepository.findById(transaction.getMerchantId()).orElseThrow();
            outboxWriter.paymentStatusChanged(transaction, merchant);
            return new Result(true, previous, update.status());
        });
        if (result.changed()) {
            log.info("Transaction {} {} -> {} ({})", transactionId, result.previous(), result.current(), source);
            auditService.success(actor, PaymentAuditActions.PAYMENT_STATUS_CHANGED, PaymentAuditActions.ENTITY_TRANSACTION,
                    transactionId, result.previous() + " -> " + result.current() + " source=" + source);
        }
        return result;
    }
}
