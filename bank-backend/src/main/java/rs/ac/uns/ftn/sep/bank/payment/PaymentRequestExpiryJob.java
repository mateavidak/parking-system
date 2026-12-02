package rs.ac.uns.ftn.sep.bank.payment;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import rs.ac.uns.ftn.sep.bank.domain.PaymentRequestStatus;
import rs.ac.uns.ftn.sep.bank.repository.PaymentRequestRepository;

/** Every {@code app.payment-request.expiry-poll-ms}: CREATED requests past expires_at -> EXPIRED + callback. */
@Component
public class PaymentRequestExpiryJob {

    private static final Logger log = LoggerFactory.getLogger(PaymentRequestExpiryJob.class);
    private static final int BATCH = 100;

    private final PaymentRequestRepository repository;
    private final PaymentRequestExpirer expirer;
    private final TransactionTemplate tx;
    private final Clock clock;

    public PaymentRequestExpiryJob(PaymentRequestRepository repository, PaymentRequestExpirer expirer,
            PlatformTransactionManager transactionManager, Clock clock) {
        this.repository = repository;
        this.expirer = expirer;
        this.tx = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${app.payment-request.expiry-poll-ms}",
            initialDelayString = "${app.payment-request.expiry-poll-ms}")
    public void run() {
        List<UUID> ids = repository.findIdsByStatusAndExpiresAtBefore(PaymentRequestStatus.CREATED, clock.instant(),
                PageRequest.of(0, BATCH));
        for (UUID id : ids) {
            try {
                tx.executeWithoutResult(status -> repository.findByIdForUpdate(id)
                        .filter(r -> r.getStatus() == PaymentRequestStatus.CREATED && r.isExpiredAt(clock.instant()))
                        .ifPresent(expirer::expire));
            } catch (RuntimeException ex) {
                log.error("Payment request {} could not be expired: {}", id, ex.getClass().getSimpleName());
            }
        }
        if (!ids.isEmpty()) {
            log.info("Expired payment requests processed: {}", ids.size());
        }
    }
}
