package rs.ac.uns.ftn.sep.psp.payment;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.Currency;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import rs.ac.uns.ftn.sep.psp.api.ApiException;
import rs.ac.uns.ftn.sep.psp.domain.Merchant;
import rs.ac.uns.ftn.sep.psp.domain.PspTransaction;
import rs.ac.uns.ftn.sep.psp.domain.PspTransactionStatus;
import rs.ac.uns.ftn.sep.psp.payment.PaymentDtos.InitiatePaymentRequest;
import rs.ac.uns.ftn.sep.psp.payment.PaymentDtos.InitiatePaymentResponse;
import rs.ac.uns.ftn.sep.psp.payment.PaymentDtos.PaymentStatusResponse;
import rs.ac.uns.ftn.sep.psp.repository.MerchantPaymentMethodRepository;
import rs.ac.uns.ftn.sep.psp.repository.MerchantRepository;
import rs.ac.uns.ftn.sep.psp.security.MerchantPrincipal;
import rs.ac.uns.ftn.sep.psp.service.AuditService;

/** Payment initialization (step 1) and status query of the merchant (Z4). */
@Service
public class PaymentService {

    private static final Pattern CURRENCY = Pattern.compile("^[A-Z]{3}$");
    private static final Pattern GLOBAL_TRANSACTION_ID = Pattern.compile("^[A-Za-z0-9._:-]{1,255}$");
    private static final int MAX_SCALE = 2;
    private static final int MAX_PRECISION = 19;

    private final PaymentTransactionRepository repository;
    private final MerchantRepository merchantRepository;
    private final MerchantPaymentMethodRepository methodRepository;
    private final PaymentTokens tokens;
    private final PaymentReconciler reconciler;
    private final AuditService auditService;
    private final PaymentProperties properties;
    private final String pspFrontendUrl;
    private final Clock clock;
    private final TransactionTemplate tx;

    public PaymentService(PaymentTransactionRepository repository, MerchantRepository merchantRepository,
            MerchantPaymentMethodRepository methodRepository, PaymentTokens tokens, PaymentReconciler reconciler,
            AuditService auditService, PaymentProperties properties,
            @Value("${app.services.psp-frontend-url}") String pspFrontendUrl, Clock clock,
            PlatformTransactionManager transactionManager) {
        this.repository = repository;
        this.merchantRepository = merchantRepository;
        this.methodRepository = methodRepository;
        this.tokens = tokens;
        this.reconciler = reconciler;
        this.auditService = auditService;
        this.properties = properties;
        this.pspFrontendUrl = pspFrontendUrl.endsWith("/")
                ? pspFrontendUrl.substring(0, pspFrontendUrl.length() - 1)
                : pspFrontendUrl;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
    }

    public record InitiateResult(InitiatePaymentResponse response, boolean created) {
    }

    private record Validated(BigDecimal amount, String currency, UUID orderId, Instant merchantTimestamp) {
    }

    public InitiateResult initiate(MerchantPrincipal principal, InitiatePaymentRequest request) {
        Validated data = validate(principal, request);
        Merchant merchant = merchantRepository.findById(principal.merchantId()).orElseThrow();
        if (!merchant.hasAllUrls() || methodRepository.countActiveForMerchant(merchant.getId()) == 0) {
            throw reject(principal, null, "merchant not configured (URLs or payment methods)",
                    ApiException.conflict("Klijent nema podešene sve URL-ove ili nijedan aktivan način plaćanja"));
        }
        try {
            return initiateOnce(principal, data);
        } catch (DataIntegrityViolationException ex) {
            // A concurrent request with the same merchantOrderId won: treat this one as a repeat.
            return initiateOnce(principal, data);
        }
    }

    private InitiateResult initiateOnce(MerchantPrincipal principal, Validated data) {
        String token = tokens.generate();
        String tokenHash = tokens.hash(token);
        Instant now = clock.instant();
        Instant expiresAt = now.plus(Duration.ofMinutes(properties.tokenTtlMinutes())).truncatedTo(ChronoUnit.SECONDS);
        InitiateResult result = tx.execute(status -> {
            Optional<PspTransaction> existing = repository.findByMerchantOrderForUpdate(principal.merchantId(),
                    data.orderId());
            if (existing.isPresent()) {
                return repeated(principal, existing.get(), data, token, tokenHash, now);
            }
            PspTransaction transaction = new PspTransaction();
            transaction.setMerchantId(principal.merchantId());
            transaction.setMerchantOrderId(data.orderId());
            transaction.setMerchantTimestamp(data.merchantTimestamp());
            transaction.setAmount(data.amount());
            transaction.setCurrency(data.currency());
            transaction.setStatus(PspTransactionStatus.CREATED);
            transaction.setPaymentTokenHash(tokenHash);
            transaction.setExpiresAt(expiresAt);
            transaction = repository.saveAndFlush(transaction);
            return new InitiateResult(response(transaction, token), true);
        });
        auditService.success(principal.merchantCode(),
                result.created() ? PaymentAuditActions.PAYMENT_INITIATED : PaymentAuditActions.PAYMENT_TOKEN_RENEWED,
                PaymentAuditActions.ENTITY_TRANSACTION, result.response().pspTransactionId(),
                "merchantOrderId=" + data.orderId() + " amount=" + data.amount() + " " + data.currency());
        return result;
    }

    /**
     * Same merchantOrderId again (e.g. a double click in the shop): a different amount or currency is
     * rejected; a CREATED, unexpired transaction gets a new token (the old link stops working).
     */
    private InitiateResult repeated(MerchantPrincipal principal, PspTransaction transaction, Validated data,
            String token, String tokenHash, Instant now) {
        if (transaction.getAmount().compareTo(data.amount()) != 0 || !transaction.getCurrency().equals(data.currency())) {
            throw reject(principal, transaction, "repeated merchantOrderId with a different amount or currency",
                    ApiException.conflict("Nalog sa istim merchantOrderId već postoji sa drugim iznosom ili valutom"));
        }
        if (transaction.getStatus() != PspTransactionStatus.CREATED || !now.isBefore(transaction.getExpiresAt())) {
            throw reject(principal, transaction, "repeated merchantOrderId, status " + transaction.getStatus(),
                    ApiException.conflict("Plaćanje za ovaj nalog je već u statusu " + transaction.getStatus()));
        }
        transaction.setPaymentTokenHash(tokenHash);
        repository.saveAndFlush(transaction);
        return new InitiateResult(response(transaction, token), false);
    }

    public PaymentStatusResponse status(MerchantPrincipal principal, String merchantOrderId) {
        UUID orderId = parseUuid(merchantOrderId);
        PspTransaction transaction = orderId == null ? null
                : repository.findByMerchantIdAndMerchantOrderId(principal.merchantId(), orderId).orElse(null);
        return statusOf(principal, transaction);
    }

    /** Spec 6b: same as {@link #status}, found by the bank's GLOBAL_TRANSACTION_ID (only own transactions). */
    public PaymentStatusResponse statusByGlobalTransactionId(MerchantPrincipal principal, String globalTransactionId) {
        PspTransaction transaction = globalTransactionId == null
                || !GLOBAL_TRANSACTION_ID.matcher(globalTransactionId).matches() ? null
                : repository.findFirstByMerchantIdAndGlobalTransactionIdOrderByCreatedAtDesc(principal.merchantId(),
                        globalTransactionId).orElse(null);
        return statusOf(principal, transaction);
    }

    private PaymentStatusResponse statusOf(MerchantPrincipal principal, PspTransaction transaction) {
        if (transaction == null) {
            throw ApiException.notFound("Transakcija nije pronađena");
        }
        if (transaction.getStatus() == PspTransactionStatus.PENDING) {
            reconciler.reconcile(transaction.getId());
            transaction = repository.findById(transaction.getId()).orElseThrow();
        }
        auditService.success(principal.merchantCode(), PaymentAuditActions.PAYMENT_STATUS_QUERY,
                PaymentAuditActions.ENTITY_TRANSACTION, transaction.getId(), "status=" + transaction.getStatus());
        return new PaymentStatusResponse(transaction.getMerchantOrderId().toString(), transaction.getId().toString(),
                transaction.getStatus().name(), transaction.getPaymentMethodCode(), transaction.getGlobalTransactionId(),
                transaction.getMaskedPan(), transaction.getAmount(), transaction.getCurrency(),
                transaction.getUpdatedAt() == null ? null : transaction.getUpdatedAt().truncatedTo(ChronoUnit.SECONDS).toString());
    }

    private Validated validate(MerchantPrincipal principal, InitiatePaymentRequest request) {
        if (request == null) {
            throw reject(principal, null, "missing body", ApiException.badRequest("Zahtev nije u ispravnom formatu"));
        }
        BigDecimal amount = request.amount();
        if (amount == null || amount.signum() <= 0 || amount.stripTrailingZeros().scale() > MAX_SCALE
                || amount.setScale(MAX_SCALE, RoundingMode.UNNECESSARY).precision() > MAX_PRECISION) {
            throw reject(principal, null, "invalid amount",
                    ApiException.badRequest("Iznos mora biti veći od nule, sa najviše 2 decimale"));
        }
        String currency = request.currency();
        if (currency == null || !CURRENCY.matcher(currency).matches() || !isIsoCurrency(currency)) {
            throw reject(principal, null, "invalid currency",
                    ApiException.badRequest("Valuta mora biti važeći ISO 4217 kod"));
        }
        UUID orderId = parseUuid(request.merchantOrderId());
        if (orderId == null) {
            throw reject(principal, null, "invalid merchantOrderId",
                    ApiException.badRequest("merchantOrderId mora biti UUID"));
        }
        Instant merchantTimestamp = parseTimestamp(request.merchantTimestamp());
        if (merchantTimestamp == null) {
            throw reject(principal, null, "invalid merchantTimestamp",
                    ApiException.badRequest("merchantTimestamp mora biti u ISO-8601 formatu"));
        }
        return new Validated(amount.setScale(MAX_SCALE, RoundingMode.UNNECESSARY), currency, orderId,
                merchantTimestamp);
    }

    private InitiatePaymentResponse response(PspTransaction transaction, String token) {
        return new InitiatePaymentResponse(transaction.getId().toString(), pspFrontendUrl + "/pay/" + token,
                transaction.getExpiresAt().truncatedTo(ChronoUnit.SECONDS).toString());
    }

    private ApiException reject(MerchantPrincipal principal, PspTransaction transaction, String reason,
            ApiException ex) {
        auditService.failure(principal.merchantCode(), PaymentAuditActions.PAYMENT_INITIATION_REJECTED,
                PaymentAuditActions.ENTITY_TRANSACTION, transaction == null ? null : transaction.getId(), reason);
        return ex;
    }

    private static boolean isIsoCurrency(String code) {
        try {
            return Currency.getInstance(code) != null;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    static UUID parseUuid(String value) {
        if (value == null) {
            return null;
        }
        try {
            UUID uuid = UUID.fromString(value.trim());
            return uuid.toString().equalsIgnoreCase(value.trim()) ? uuid : null;
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static Instant parseTimestamp(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return OffsetDateTime.parse(value.trim()).toInstant();
        } catch (DateTimeParseException ex) {
            return null;
        }
    }
}
