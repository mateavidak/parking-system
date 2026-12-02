package rs.ac.uns.ftn.sep.psp.notification;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import rs.ac.uns.ftn.sep.psp.payment.PaymentAuditActions;
import rs.ac.uns.ftn.sep.psp.payment.PaymentProperties;
import rs.ac.uns.ftn.sep.psp.repository.MerchantRepository;
import rs.ac.uns.ftn.sep.psp.security.SecretCipher;
import rs.ac.uns.ftn.sep.psp.service.AuditService;

/**
 * Delivers outbox webhooks (Z4). Due events are claimed with SELECT ... FOR UPDATE SKIP LOCKED and
 * leased for {@code outbox-lease-seconds}; each one is sent outside the DB transaction. 2xx -> SENT;
 * after the n-th failed attempt the next one is scheduled after {@code outbox-retry-delays[n-1]}, so
 * every configured delay is used once (first send + one retry per delay). When the retry after the
 * last delay also fails, the event becomes FAILED and is audited. The merchant can always query the
 * status.
 */
@Component
public class OutboxDispatcher {

    private static final Logger log = LoggerFactory.getLogger(OutboxDispatcher.class);
    private static final int ERROR_MAX = 500;

    private final OutboxEventRepository repository;
    private final MerchantRepository merchantRepository;
    private final SecretCipher secretCipher;
    private final WebhookClient webhookClient;
    private final AuditService auditService;
    private final PaymentProperties properties;
    private final TransactionTemplate tx;
    private final Clock clock;

    public OutboxDispatcher(OutboxEventRepository repository, MerchantRepository merchantRepository,
            SecretCipher secretCipher, WebhookClient webhookClient, AuditService auditService,
            PaymentProperties properties, PlatformTransactionManager transactionManager, Clock clock) {
        this.repository = repository;
        this.merchantRepository = merchantRepository;
        this.secretCipher = secretCipher;
        this.webhookClient = webhookClient;
        this.auditService = auditService;
        this.properties = properties;
        this.tx = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    private record Claim(UUID id, UUID merchantId, UUID aggregateId, String targetUrl, String payload) {
    }

    @Scheduled(fixedDelayString = "${app.payment.outbox-poll-ms}", initialDelayString = "${app.payment.outbox-poll-ms}")
    public void scheduled() {
        try {
            dispatch();
        } catch (RuntimeException ex) {
            log.error("Outbox dispatch failed: {}", ex.getClass().getSimpleName());
        }
    }

    /** Sends all due events once; returns the number of claimed events. */
    public int dispatch() {
        Instant now = clock.instant();
        List<Claim> claims = tx.execute(status -> repository.lockDue(now, properties.outboxBatchSize()).stream()
                .map(event -> {
                    event.setNextAttemptAt(now.plusSeconds(properties.outboxLeaseSeconds()));
                    return new Claim(event.getId(), event.getMerchantId(), event.getAggregateId(),
                            event.getTargetUrl(), event.getPayload());
                })
                .toList());
        for (Claim claim : claims) {
            WebhookClient.Delivery delivery = deliver(claim);
            // The audit entry is written after the transaction (it uses its own connection).
            Runnable audit = tx.execute(status -> repository.findById(claim.id())
                    .map(event -> record(event, delivery))
                    .orElse(() -> { }));
            audit.run();
        }
        return claims.size();
    }

    private WebhookClient.Delivery deliver(Claim claim) {
        String secret;
        try {
            secret = merchantRepository.findById(claim.merchantId())
                    .map(m -> secretCipher.decrypt(m.getWebhookSecretEncrypted()))
                    .orElse(null);
        } catch (RuntimeException ex) {
            secret = null;
        }
        if (secret == null) {
            return new WebhookClient.Delivery(false, "merchant shared secret unavailable");
        }
        return webhookClient.send(claim.targetUrl(), claim.id().toString(), claim.payload(), secret);
    }

    private Runnable record(OutboxEvent event, WebhookClient.Delivery delivery) {
        Instant now = clock.instant();
        int attempts = event.getAttempts() + 1;
        event.setAttempts(attempts);
        if (delivery.success()) {
            event.setStatus(OutboxEventStatus.SENT);
            event.setSentAt(now);
            event.setLastError(null);
            log.info("Webhook {} delivered (attempt {})", event.getId(), attempts);
            UUID id = event.getId();
            String details = "transaction=" + event.getAggregateId() + " attempt=" + attempts;
            return () -> auditService.success("psp", PaymentAuditActions.WEBHOOK_DELIVERY,
                    PaymentAuditActions.ENTITY_OUTBOX_EVENT, id, details);
        }
        String error = delivery.error() == null ? "unknown" : delivery.error();
        event.setLastError(error.length() > ERROR_MAX ? error.substring(0, ERROR_MAX) : error);
        if (attempts >= properties.maxWebhookAttempts()) {
            event.setStatus(OutboxEventStatus.FAILED);
            log.warn("Webhook {} FAILED after {} attempts: {}", event.getId(), attempts, error);
            UUID id = event.getId();
            String details = "transaction=" + event.getAggregateId() + " failed after " + attempts + " attempts: "
                    + error;
            return () -> auditService.failure("psp", PaymentAuditActions.WEBHOOK_DELIVERY,
                    PaymentAuditActions.ENTITY_OUTBOX_EVENT, id, details);
        }
        Duration delay = properties.outboxRetryDelays().get(attempts - 1);
        event.setNextAttemptAt(now.plus(delay));
        log.info("Webhook {} attempt {} failed ({}), next in {}", event.getId(), attempts, error, delay);
        return () -> { };
    }
}
