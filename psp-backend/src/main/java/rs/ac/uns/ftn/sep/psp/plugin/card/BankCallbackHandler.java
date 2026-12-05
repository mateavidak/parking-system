package rs.ac.uns.ftn.sep.psp.plugin.card;

import java.time.Clock;
import java.time.Instant;
import java.time.format.DateTimeParseException;

import org.springframework.http.HttpHeaders;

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
 * Authenticates bank callbacks using the merchant's credentials for the selected payment method.
 */
final class BankCallbackHandler implements PluginCallbackHandler {

    private static final String ACTOR = "bank";
    private static final String UNAUTHORIZED = "Neuspešna autentifikacija zahteva";

    private final String code;
    private final PaymentTransactionRepository repository;
    private final MerchantMethodConfigs configs;
    private final StatusApplier statusApplier;
    private final HmacSigner hmacSigner;
    private final AuditService auditService;
    private final JsonMapper jsonMapper;
    private final RequestAuthProperties authProperties;
    private final Clock clock;

    BankCallbackHandler(String code, PaymentTransactionRepository repository, MerchantMethodConfigs configs,
            StatusApplier statusApplier, HmacSigner hmacSigner, AuditService auditService, JsonMapper jsonMapper,
            RequestAuthProperties authProperties, Clock clock) {
        this.code = code;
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
        return code;
    }

    @Override
    public void handle(HttpHeaders headers, String rawBody) {
        JsonNode body;
        try {
            body = jsonMapper.readTree(rawBody);
        } catch (RuntimeException ex) {
            throw reject(null, "unreadable body");
        }
        String paymentId = BankPaymentCredentials.text(body, "paymentId");
        String stan = BankPaymentCredentials.text(body, "stan");
        Instant pspTimestamp = parseInstant(BankPaymentCredentials.text(body, "pspTimestamp"));
        if (paymentId == null || stan == null || pspTimestamp == null) {
            throw reject(null, "missing paymentId, stan or pspTimestamp");
        }
        PspTransaction transaction = repository.findByPaymentMethodCodeAndProviderReferenceAndStanAndPspTimestamp(
                code, paymentId, stan, pspTimestamp).orElseThrow(() -> reject(null, "unknown bank transaction"));
        BankPaymentCredentials config;
        try {
            config = BankPaymentCredentials.parse(configs.decrypt(transaction.getMerchantId(), code), jsonMapper);
        } catch (RuntimeException ex) {
            throw reject(transaction, code + " config unavailable");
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
        String bankStatus = BankPaymentCredentials.text(body, "status");
        PspTransactionStatus status = BankStatusMapper.toPsp(bankStatus);
        if (status == null || !PaymentStatuses.isFinal(status)) {
            throw ApiException.badRequest("Nepoznat status plaćanja");
        }
        StatusApplier.Result result = statusApplier.apply(transaction.getId(), new StatusApplier.StatusUpdate(status,
                BankPaymentCredentials.text(body, "globalTransactionId"),
                parseInstant(BankPaymentCredentials.text(body, "acquirerTimestamp")),
                "CARD".equals(code) ? BankPaymentCredentials.text(body, "maskedPan") : null), ACTOR, "bank callback");
        auditService.success(ACTOR, PaymentAuditActions.PLUGIN_CALLBACK, PaymentAuditActions.ENTITY_TRANSACTION,
                transaction.getId(), code + " bank status=" + bankStatus + (result.changed() ? "" : " (already final, ignored)"));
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
                transaction == null ? null : transaction.getId(), code + " callback rejected: " + reason);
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
