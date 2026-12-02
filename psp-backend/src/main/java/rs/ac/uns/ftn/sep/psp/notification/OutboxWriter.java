package rs.ac.uns.ftn.sep.psp.notification;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import jakarta.persistence.EntityManager;
import rs.ac.uns.ftn.sep.psp.domain.Merchant;
import rs.ac.uns.ftn.sep.psp.domain.PspTransaction;
import tools.jackson.databind.json.JsonMapper;

/** Adds a PAYMENT_STATUS_CHANGED webhook to the outbox, inside the caller's DB transaction. */
@Component
public class OutboxWriter {

    private static final Logger log = LoggerFactory.getLogger(OutboxWriter.class);

    private final EntityManager entityManager;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    public OutboxWriter(EntityManager entityManager, JsonMapper jsonMapper, Clock clock) {
        this.entityManager = entityManager;
        this.jsonMapper = jsonMapper;
        this.clock = clock;
    }

    /** Returns false (nothing stored) when the merchant has no webhook URL. */
    public boolean paymentStatusChanged(PspTransaction transaction, Merchant merchant) {
        if (merchant.getWebhookUrl() == null || merchant.getWebhookUrl().isBlank()) {
            log.warn("Merchant {} has no webhook URL; status of {} is available only by status query",
                    merchant.getMerchantCode(), transaction.getId());
            return false;
        }
        UUID eventId = UUID.randomUUID();
        Instant now = clock.instant();
        WebhookPayload payload = new WebhookPayload(eventId.toString(), transaction.getMerchantOrderId().toString(),
                transaction.getId().toString(), transaction.getStatus().name(), transaction.getPaymentMethodCode(),
                transaction.getGlobalTransactionId(), transaction.getMaskedPan(), transaction.getAmount(),
                transaction.getCurrency(), now.truncatedTo(ChronoUnit.SECONDS).toString());
        entityManager.persist(new OutboxEvent(eventId, merchant.getId(), transaction.getId(),
                WebhookPayload.EVENT_PAYMENT_STATUS_CHANGED, jsonMapper.writeValueAsString(payload),
                merchant.getWebhookUrl(), now));
        return true;
    }
}
