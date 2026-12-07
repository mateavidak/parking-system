package rs.ac.uns.ftn.sep.psp.payment;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import rs.ac.uns.ftn.sep.psp.domain.PspTransaction;
import rs.ac.uns.ftn.sep.psp.domain.PspTransactionStatus;
import rs.ac.uns.ftn.sep.psp.plugin.PaymentPlugin;
import rs.ac.uns.ftn.sep.psp.plugin.PaymentStatusQuery;
import rs.ac.uns.ftn.sep.psp.plugin.PluginPaymentStatus;

/**
 * Reconciles transactions with providers when a callback does not arrive.
 * <ul>
 * <li>CREATED past expires_at (no payment was started) -> EXPIRED.</li>
 * <li>PENDING older than {@code reconcile-after-minutes} -> status query to the provider (plugin) and
 * StatusApplier. Only the provider's answer ends a PENDING payment, also after its deadline: without
 * a final answer it stays PENDING (the money may already be reserved) and is asked about again. If the
 * provider answers that it has no such payment, the transaction becomes EXPIRED once expires_at passed
 * more than {@code reconcile-after-minutes} ago.</li>
 * </ul>
 */
@Component
public class PaymentReconciler {

    private static final Logger log = LoggerFactory.getLogger(PaymentReconciler.class);
    private static final String ACTOR = "psp";
    private static final int BATCH = 50;

    private final PaymentTransactionRepository repository;
    private final PaymentPlugins plugins;
    private final MerchantMethodConfigs configs;
    private final StatusApplier statusApplier;
    private final PaymentProperties properties;
    private final Clock clock;

    public PaymentReconciler(PaymentTransactionRepository repository, PaymentPlugins plugins,
            MerchantMethodConfigs configs, StatusApplier statusApplier, PaymentProperties properties, Clock clock) {
        this.repository = repository;
        this.plugins = plugins;
        this.configs = configs;
        this.statusApplier = statusApplier;
        this.properties = properties;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${app.payment.reconcile-poll-ms}", initialDelayString = "${app.payment.reconcile-poll-ms}")
    public void scheduled() {
        try {
            run();
        } catch (RuntimeException ex) {
            log.error("Reconciliation failed: {}", ex.getClass().getSimpleName());
        }
    }

    public void run() {
        Instant now = clock.instant();
        List<UUID> expired = repository.findIdsByStatusExpiredBefore(PspTransactionStatus.CREATED, now,
                PageRequest.of(0, BATCH));
        for (UUID id : expired) {
            statusApplier.apply(id, StatusApplier.StatusUpdate.of(PspTransactionStatus.EXPIRED), ACTOR,
                    "reconciler: payment link expired");
        }
        List<UUID> pending = repository.findIdsByStatusUpdatedBefore(PspTransactionStatus.PENDING,
                now.minus(after()), PageRequest.of(0, BATCH));
        for (UUID id : pending) {
            try {
                reconcile(id);
            } catch (RuntimeException ex) {
                log.warn("Transaction {} could not be reconciled: {}", id, ex.getClass().getSimpleName());
            }
        }
    }

    /**
     * Asks the provider for the status of a PENDING transaction and applies a final outcome. Used by
     * the reconciler, the merchant status query and the customer's return from the provider.
     */
    public void reconcile(UUID transactionId) {
        PspTransaction transaction = repository.findById(transactionId).orElse(null);
        if (transaction == null || transaction.getStatus() != PspTransactionStatus.PENDING) {
            return;
        }
        Optional<PaymentPlugin> plugin = plugins.find(transaction.getPaymentMethodCode());
        PspTransactionStatus reported = null;
        PluginPaymentStatus status = null;
        boolean unknownToProvider = false;
        if (plugin.isPresent()) {
            try {
                status = plugin.get().getStatus(new PaymentStatusQuery(transaction.getId(),
                        transaction.getProviderReference(), transaction.getStan(), transaction.getPspTimestamp(),
                        configs.decrypt(transaction.getMerchantId(), transaction.getPaymentMethodCode())));
                reported = status == null ? null : PaymentStatuses.parse(status.status());
            } catch (RuntimeException ex) {
                unknownToProvider = ex instanceof PaymentProviderException provider
                        && provider.kind() == PaymentProviderException.Kind.NOT_FOUND;
                log.warn("Status query for order {} failed: {}",
                        transaction.getMerchantOrderId(),
                        unknownToProvider ? "payment unknown to the provider" : ex.getClass().getSimpleName());
            }
        } else {
            log.warn("No plugin for order {}, transaction stays PENDING", transaction.getMerchantOrderId());
        }
        if (reported != null && PaymentStatuses.isFinal(reported)) {
            statusApplier.apply(transactionId, new StatusApplier.StatusUpdate(reported, status.externalTransactionId(),
                    status.occurredAt(), status.maskedPan()), ACTOR, "status query");
        } else if (unknownToProvider && transaction.getExpiresAt().plus(after()).isBefore(clock.instant())) {
            statusApplier.apply(transactionId, StatusApplier.StatusUpdate.of(PspTransactionStatus.EXPIRED), ACTOR,
                    "status query: payment unknown to the provider after the deadline");
        }
    }

    private Duration after() {
        return Duration.ofMinutes(properties.reconcileAfterMinutes());
    }
}
