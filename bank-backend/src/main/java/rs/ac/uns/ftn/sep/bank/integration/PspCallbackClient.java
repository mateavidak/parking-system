package rs.ac.uns.ftn.sep.bank.integration;

import java.time.Clock;
import java.time.Duration;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.boot.ssl.SslBundles;
import org.springframework.core.task.TaskExecutor;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.client.RestClient;

import rs.ac.uns.ftn.sep.bank.config.AsyncConfig;
import rs.ac.uns.ftn.sep.bank.config.HttpClientConfig;
import rs.ac.uns.ftn.sep.bank.config.PaymentRequestProperties;
import rs.ac.uns.ftn.sep.bank.config.PspProperties;
import rs.ac.uns.ftn.sep.bank.domain.BankMerchant;
import rs.ac.uns.ftn.sep.bank.domain.PaymentRequestType;
import rs.ac.uns.ftn.sep.bank.payment.PaymentRequestDtos.PspCallback;
import rs.ac.uns.ftn.sep.bank.repository.BankMerchantRepository;
import rs.ac.uns.ftn.sep.bank.security.HmacSigner;
import rs.ac.uns.ftn.sep.bank.security.SecretCipher;
import rs.ac.uns.ftn.sep.bank.service.AuditActions;
import rs.ac.uns.ftn.sep.bank.service.AuditService;
import tools.jackson.databind.json.JsonMapper;

/**
 * Sends the payment outcome to the PSP (step 6, Z5): POST {PSP}/api/v1/plugin-callbacks/CARD signed
 * with the merchant's HMAC key. Sent asynchronously and only after the DB transaction is committed,
 * with up to {@code app.payment-request.callback-retries} quick attempts. If every attempt fails,
 * only an audit entry is written: the PSP learns the outcome with its own status query.
 */
@Component
public class PspCallbackClient {

    private static final Logger log = LoggerFactory.getLogger(PspCallbackClient.class);
    private static final Duration RETRY_PAUSE = Duration.ofMillis(500);

    private final RestClient restClient;
    private final TaskExecutor executor;
    private final BankMerchantRepository merchantRepository;
    private final SecretCipher secretCipher;
    private final HmacSigner hmacSigner;
    private final AuditService auditService;
    private final JsonMapper jsonMapper;
    private final PspProperties pspProperties;
    private final PaymentRequestProperties properties;
    private final Clock clock;

    public PspCallbackClient(RestClient.Builder restClientBuilder, SslBundles sslBundles,
            @Qualifier(AsyncConfig.CALLBACK_EXECUTOR) TaskExecutor executor, BankMerchantRepository merchantRepository,
            SecretCipher secretCipher, HmacSigner hmacSigner, AuditService auditService, JsonMapper jsonMapper,
            PspProperties pspProperties, PaymentRequestProperties properties, Clock clock) {
        Duration timeout = Duration.ofSeconds(properties.callbackTimeoutSeconds());
        HttpClientSettings settings = HttpClientSettings
                .ofSslBundle(sslBundles.getBundle(HttpClientConfig.CLIENT_SSL_BUNDLE))
                .withTimeouts(timeout, timeout);
        this.restClient = restClientBuilder
                .requestFactory(ClientHttpRequestFactoryBuilder.detect().build(settings))
                .build();
        this.executor = executor;
        this.merchantRepository = merchantRepository;
        this.secretCipher = secretCipher;
        this.hmacSigner = hmacSigner;
        this.auditService = auditService;
        this.jsonMapper = jsonMapper;
        this.pspProperties = pspProperties;
        this.properties = properties;
        this.clock = clock;
    }

    /** Sends the callback after the current transaction commits (immediately if there is none). */
    public void sendAfterCommit(UUID bankMerchantId, PspCallback callback) {
        sendAfterCommit(bankMerchantId, PaymentRequestType.CARD, callback);
    }

    public void sendAfterCommit(UUID bankMerchantId, PaymentRequestType type, PspCallback callback) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    executor.execute(() -> send(bankMerchantId, type, callback));
                }
            });
        } else {
            executor.execute(() -> send(bankMerchantId, type, callback));
        }
    }

    /** Synchronous send with retries; never throws. */
    private boolean send(UUID bankMerchantId, PaymentRequestType type, PspCallback callback) {
        BankMerchant merchant = merchantRepository.findById(bankMerchantId).orElse(null);
        if (merchant == null) {
            log.error("PSP callback skipped: bank merchant {} not found", bankMerchantId);
            return false;
        }
        String body;
        String key;
        try {
            body = jsonMapper.writeValueAsString(callback);
            key = secretCipher.decrypt(merchant.getHmacKeyEncrypted());
        } catch (RuntimeException ex) {
            log.error("PSP callback for payment request {} cannot be prepared: {}", callback.stan(),
                    ex.getClass().getSimpleName());
            audit(merchant, callback, false, "callback could not be prepared");
            return false;
        }
        int attempts = Math.max(1, properties.callbackRetries());
        String lastError = null;
        for (int attempt = 1; attempt <= attempts; attempt++) {
            try {
                String timestamp = Long.toString(clock.instant().getEpochSecond());
                restClient.post()
                        .uri(type == PaymentRequestType.CARD ? pspProperties.callbackUrl() : pspProperties.qrCallbackUrl())
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Bank-Merchant-Id", merchant.getMerchantId())
                        .header("X-Timestamp", timestamp)
                        .header("X-Signature", hmacSigner.sign(key, timestamp + "." + body))
                        .body(body)
                        .retrieve()
                        .toBodilessEntity();
                log.info("PSP callback sent: stan={} status={} attempt={}", callback.stan(), callback.status(), attempt);
                audit(merchant, callback, true, "status=" + callback.status() + " attempt=" + attempt);
                return true;
            } catch (RuntimeException ex) {
                lastError = ex.getClass().getSimpleName();
                log.warn("PSP callback attempt {}/{} failed: stan={} error={}", attempt, attempts, callback.stan(),
                        lastError);
                pause(attempt, attempts);
            }
        }
        audit(merchant, callback, false, "status=" + callback.status() + " failed after " + attempts
                + " attempts (" + lastError + "); PSP will query the status");
        return false;
    }

    private void audit(BankMerchant merchant, PspCallback callback, boolean success, String details) {
        String entityId = "stan=" + callback.stan();
        if (success) {
            auditService.success("bank", AuditActions.PSP_CALLBACK, AuditActions.ENTITY_PAYMENT_REQUEST, entityId,
                    "merchant=" + merchant.getMerchantId() + " " + details);
        } else {
            auditService.failure("bank", AuditActions.PSP_CALLBACK, AuditActions.ENTITY_PAYMENT_REQUEST, entityId,
                    "merchant=" + merchant.getMerchantId() + " " + details);
        }
    }

    private static void pause(int attempt, int attempts) {
        if (attempt >= attempts) {
            return;
        }
        try {
            Thread.sleep(RETRY_PAUSE.toMillis() * attempt);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }
}
