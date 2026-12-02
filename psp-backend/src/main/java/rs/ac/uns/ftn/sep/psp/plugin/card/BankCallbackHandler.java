package rs.ac.uns.ftn.sep.psp.plugin.card;

import java.time.Clock;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Optional;

import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;

import rs.ac.uns.ftn.sep.psp.api.ApiException;
import rs.ac.uns.ftn.sep.psp.callback.PluginCallbackHandler;
import rs.ac.uns.ftn.sep.psp.config.RequestAuthProperties;
import rs.ac.uns.ftn.sep.psp.domain.PspTransaction;
import rs.ac.uns.ftn.sep.psp.domain.PspTransactionStatus;
import rs.ac.uns.ftn.sep.psp.payment.MerchantMethodConfigs;
import rs.ac.uns.ftn.sep.psp.payment.PaymentAuditActions;
import rs.ac.uns.ftn.sep.psp.payment.PaymentStatuses;
import rs.ac.uns.ftn.sep.psp.payment.PaymentTransactionRepository;
import rs.ac.uns.ftn.sep.psp.payment.StatusApplier;
import rs.ac.uns.ftn.sep.psp.security.HmacSigner;
import rs.ac.uns.ftn.sep.psp.service.AuditService;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Bank callback (step 6, Z5): the transaction is found by (stan, pspTimestamp), paymentId must equal
 * its provider_reference, and X-Bank-Merchant-Id and the signature are checked with the CARD config
 * of that merchant. Any mismatch -> 401 + audit FAILURE. A final transaction is not changed again.
 */
@Component
class BankCallbackHandler implements PluginCallbackHandler {

    private static final String ACTOR = "bank";
    private static final String UNAUTHORIZED = "Neuspešna autentifikacija zahteva";

    private final PaymentTransactionRepository repository;
    private final MerchantMethodConfigs configs;
    private final StatusApplier statusApplier;
    private final HmacSigner hmacSigner;
    private final AuditService auditService;
    private final JsonMapper jsonMapper;
    private final RequestAuthProperties authProperties;
    private final Clock clock;

    BankCallbackHandler(PaymentTransactionRepository repository, MerchantMethodConfigs configs,
            StatusApplier statusApplier, HmacSigner hmacSigner, AuditService auditService, JsonMapper jsonMapper,
            RequestAuthProperties authProperties, Clock clock) {
        this.repository = repository;
        this.configs = configs;
        this.statusApplier = statusApplier;
        this.hmacSigner = hmacSigner;
        this.auditService = auditService;
        this.jsonMapper = jsonMapper;
        this.authProperties = authProperties;
        this.clock = clock;
    }

    @Override
    public String code() {
        return BankCardPlugin.CODE;
    }

    @Override
    public void handle(HttpHeaders headers, String rawBody) {
        JsonNode body;
        try {
            body = jsonMapper.readTree(rawBody);
        } catch (RuntimeException ex) {
            throw reject(null, "unreadable body");
        }
        String paymentId = BankCardConfig.text(body, "paymentId");
        String stan = BankCardConfig.text(body, "stan");
        Instant pspTimestamp = parseInstant(BankCardConfig.text(body, "pspTimestamp"));
        if (paymentId == null || stan == null || pspTimestamp == null) {
            throw reject(null, "missing paymentId, stan or pspTimestamp");
        }
        Optional<PspTransaction> found = repository.findFirstByStanAndPspTimestamp(stan, pspTimestamp);
        if (found.isEmpty() || !BankCardPlugin.CODE.equals(found.get().getPaymentMethodCode())
                || !paymentId.equals(found.get().getProviderReference())) {
            throw reject(found.orElse(null), "unknown transaction or paymentId mismatch");
        }
        PspTransaction transaction = found.get();
        BankCardConfig config;
        try {
            config = BankCardConfig.parse(configs.decrypt(transaction.getMerchantId(), BankCardPlugin.CODE), jsonMapper);
        } catch (RuntimeException ex) {
            throw reject(transaction, "CARD config unavailable");
        }
        String merchantHeader = headers.getFirst("X-Bank-Merchant-Id");
        String timestamp = headers.getFirst("X-Timestamp");
        String signature = headers.getFirst("X-Signature");
        if (!config.bankMerchantId().equals(merchantHeader)) {
            throw reject(transaction, "X-Bank-Merchant-Id mismatch");
        }
        if (!timestampInWindow(timestamp)) {
            throw reject(transaction, "timestamp outside allowed window");
        }
        if (!hmacSigner.verify(config.bankHmacKey(), timestamp.trim() + "." + rawBody, signature)) {
            throw reject(transaction, "invalid signature");
        }
        String bankStatus = BankCardConfig.text(body, "status");
        PspTransactionStatus status = BankStatusMapper.toPsp(bankStatus);
        if (status == null || !PaymentStatuses.isFinal(status)) {
            throw ApiException.badRequest("Nepoznat status plaćanja");
        }
        StatusApplier.Result result = statusApplier.apply(transaction.getId(), new StatusApplier.StatusUpdate(status,
                BankCardConfig.text(body, "globalTransactionId"),
                parseInstant(BankCardConfig.text(body, "acquirerTimestamp")),
                BankCardConfig.text(body, "maskedPan")), ACTOR, "bank callback");
        auditService.success(ACTOR, PaymentAuditActions.PLUGIN_CALLBACK, PaymentAuditActions.ENTITY_TRANSACTION,
                transaction.getId(), "CARD bank status=" + bankStatus + (result.changed() ? "" : " (already final, ignored)"));
    }

    private boolean timestampInWindow(String timestamp) {
        if (timestamp == null) {
            return false;
        }
        try {
            long value = Long.parseLong(timestamp.trim());
            return Math.abs(clock.instant().getEpochSecond() - value) <= authProperties.timestampWindowSeconds();
        } catch (NumberFormatException ex) {
            return false;
        }
    }

    private ApiException reject(PspTransaction transaction, String reason) {
        auditService.failure(ACTOR, PaymentAuditActions.PLUGIN_CALLBACK, PaymentAuditActions.ENTITY_TRANSACTION,
                transaction == null ? null : transaction.getId(), "CARD callback rejected: " + reason);
        return ApiException.unauthorized(UNAUTHORIZED);
    }

    private static Instant parseInstant(String value) {
        if (value == null) {
            return null;
        }
        try {
            return Instant.parse(value);
        } catch (DateTimeParseException ex) {
            return null;
        }
    }
}
