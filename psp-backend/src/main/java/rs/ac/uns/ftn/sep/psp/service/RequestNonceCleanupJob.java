package rs.ac.uns.ftn.sep.psp.service;

import java.time.Clock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import rs.ac.uns.ftn.sep.psp.repository.RequestNonceRepository;

/** Deletes expired merchant request nonces (interval: app.request-auth.nonce-cleanup-interval). */
@Component
public class RequestNonceCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(RequestNonceCleanupJob.class);

    private final RequestNonceRepository repository;
    private final Clock clock;

    public RequestNonceCleanupJob(RequestNonceRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${app.request-auth.nonce-cleanup-interval}",
            initialDelayString = "${app.request-auth.nonce-cleanup-interval}")
    public void deleteExpired() {
        try {
            int deleted = repository.deleteExpired(clock.instant());
            log.debug("Deleted {} expired request nonces", deleted);
        } catch (RuntimeException ex) {
            log.warn("Expired request nonce cleanup failed: {}", ex.getClass().getSimpleName());
        }
    }
}
