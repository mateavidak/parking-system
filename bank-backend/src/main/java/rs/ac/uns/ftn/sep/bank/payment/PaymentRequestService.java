package rs.ac.uns.ftn.sep.bank.payment;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import rs.ac.uns.ftn.sep.bank.api.ApiException;
import rs.ac.uns.ftn.sep.bank.config.PaymentRequestProperties;
import rs.ac.uns.ftn.sep.bank.config.SecurityProperties;
import rs.ac.uns.ftn.sep.bank.domain.BankTransaction;
import rs.ac.uns.ftn.sep.bank.domain.PaymentRequest;
import rs.ac.uns.ftn.sep.bank.domain.PaymentRequestStatus;
import rs.ac.uns.ftn.sep.bank.domain.PaymentRequestType;
import rs.ac.uns.ftn.sep.bank.payment.PaymentRequestDtos.CreatePaymentRequest;
import rs.ac.uns.ftn.sep.bank.payment.PaymentRequestDtos.PaymentRequestResponse;
import rs.ac.uns.ftn.sep.bank.payment.PaymentRequestDtos.PaymentStatusResponse;
import rs.ac.uns.ftn.sep.bank.repository.BankTransactionRepository;
import rs.ac.uns.ftn.sep.bank.repository.PaymentRequestRepository;
import rs.ac.uns.ftn.sep.bank.security.BankMerchantPrincipal;
import rs.ac.uns.ftn.sep.bank.service.AuditActions;
import rs.ac.uns.ftn.sep.bank.service.AuditService;
import rs.ac.uns.ftn.sep.bank.service.CurrencyConverter;

/** Payment requests of the PSP (steps 2-3) and status queries (Z5). */
@Service
public class PaymentRequestService {

    private static final Pattern STAN = Pattern.compile("^\\d{6}$");

    private static final Pattern CURRENCY_FORMAT = Pattern.compile("^[A-Z]{3}$");
    private static final int MAX_AMOUNT_SCALE = 2;
    private static final int MAX_AMOUNT_PRECISION = 19;

    private final PaymentRequestRepository requestRepository;
    private final BankTransactionRepository transactionRepository;
    private final CurrencyConverter currencyConverter;
    private final AuditService auditService;
    private final PaymentRequestProperties properties;
    private final SecurityProperties securityProperties;
    private final Clock clock;
    private final TransactionTemplate tx;
    private final Map<PaymentRequestType, PaymentRequestTypeHandler> handlers;
    private final SecureRandom random = new SecureRandom();

    public PaymentRequestService(PaymentRequestRepository requestRepository,
            BankTransactionRepository transactionRepository, CurrencyConverter currencyConverter,
            AuditService auditService, PaymentRequestProperties properties, SecurityProperties securityProperties,
            Clock clock, PlatformTransactionManager transactionManager, List<PaymentRequestTypeHandler> handlers) {
        this.requestRepository = requestRepository;
        this.transactionRepository = transactionRepository;
        this.currencyConverter = currencyConverter;
        this.auditService = auditService;
        this.properties = properties;
        this.securityProperties = securityProperties;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
        Map<PaymentRequestType, PaymentRequestTypeHandler> map = new EnumMap<>(PaymentRequestType.class);
        handlers.forEach(handler -> map.put(handler.type(), handler));
        this.handlers = Map.copyOf(map);
    }

    /** Result of a create call: {@code created} is false when an identical request already existed. */
    public record CreateResult(PaymentRequestResponse response, boolean created) {
    }

    public CreateResult create(BankMerchantPrincipal merchant, CreatePaymentRequest body) {
        if (body == null) {
            throw reject(merchant, null, "missing body", ApiException.badRequest("Zahtev nije u ispravnom formatu"));
        }
        if (!merchant.merchantId().equals(body.bankMerchantId())) {
            throw reject(merchant, null, "bankMerchantId does not match the signing merchant",
                    ApiException.unauthorized("Neuspešna autentifikacija zahteva"));
        }
        PaymentRequestType type = parseType(body.type());
        PaymentRequestTypeHandler handler = type == null ? null : handlers.get(type);
        if (handler == null) {
            throw reject(merchant, null, "unsupported type", ApiException.badRequest("Nepodržan tip plaćanja"));
        }
        BigDecimal amount = validAmount(merchant, body.amount());
        String currency = body.currency();
        if (currency == null || !CURRENCY_FORMAT.matcher(currency).matches()) {
            throw reject(merchant, null, "invalid currency", ApiException.badRequest("Nepodržana valuta"));
        }
        if (!currencyConverter.isSupported(currency)) {
            // Well-formed ISO code without an exchange rate: 422 with a code the PSP can show to the customer.
            throw reject(merchant, null, "unsupported currency " + currency,
                    ApiException.unprocessable(ApiException.UNSUPPORTED_CURRENCY, "Nepodržana valuta"));
        }
        if (body.stan() == null || !STAN.matcher(body.stan()).matches()) {
            throw reject(merchant, null, "invalid STAN", ApiException.badRequest("STAN mora imati tačno 6 cifara"));
        }
        Instant pspTimestamp = validPspTimestamp(merchant, body.pspTimestamp());

        Optional<PaymentRequest> existing = requestRepository
                .findByBankMerchantIdAndStanAndPspTimestamp(merchant.id(), body.stan(), pspTimestamp);
        if (existing.isPresent()) {
            return new CreateResult(idempotent(merchant, existing.get(), type, amount, currency), false);
        }
        try {
            PaymentRequest saved = tx.execute(status -> {
                PaymentRequest request = new PaymentRequest();
                request.setPaymentId(newPaymentId());
                request.setBankMerchantId(merchant.id());
                request.setType(type);
                request.setAmount(amount.setScale(MAX_AMOUNT_SCALE));
                request.setCurrency(currency);
                request.setStan(body.stan());
                request.setPspTimestamp(pspTimestamp);
                request.setStatus(PaymentRequestStatus.CREATED);
                request.setAttemptUsed(false);
                request.setExpiresAt(clock.instant().plus(Duration.ofMinutes(properties.ttlMinutes()))
                        .truncatedTo(ChronoUnit.SECONDS));
                request = requestRepository.saveAndFlush(request);
                handler.onCreated(request);
                return request;
            });
            auditService.success(merchant.merchantId(), AuditActions.PAYMENT_REQUEST_CREATED,
                    AuditActions.ENTITY_PAYMENT_REQUEST, saved.getId(), "type=" + type + " amount=" + saved.getAmount()
                            + " " + currency + " stan=" + saved.getStan());
            return new CreateResult(response(saved, handler), true);
        } catch (DataIntegrityViolationException ex) {
            // Concurrent identical request: return the one that won.
            PaymentRequest winner = requestRepository
                    .findByBankMerchantIdAndStanAndPspTimestamp(merchant.id(), body.stan(), pspTimestamp)
                    .orElseThrow(() -> ex);
            return new CreateResult(idempotent(merchant, winner, type, amount, currency), false);
        }
    }

    public PaymentStatusResponse status(BankMerchantPrincipal merchant, String bankMerchantId, String stan,
            String pspTimestampValue) {
        if (!merchant.merchantId().equals(bankMerchantId)) {
            throw reject(merchant, null, "status query for another merchant",
                    ApiException.unauthorized("Neuspešna autentifikacija zahteva"));
        }
        if (stan == null || !STAN.matcher(stan).matches()) {
            throw ApiException.badRequest("STAN mora imati tačno 6 cifara");
        }
        Instant pspTimestamp = parseInstant(pspTimestampValue);
        if (pspTimestamp == null) {
            throw ApiException.badRequest("pspTimestamp nije u ISO-8601 formatu");
        }
        PaymentRequest request = requestRepository
                .findByBankMerchantIdAndStanAndPspTimestamp(merchant.id(), stan, pspTimestamp)
                .orElseThrow(() -> ApiException.notFound("Zahtev za plaćanje nije pronađen"));
        PaymentStatusResponse response = transactionRepository.findByPaymentRequestId(request.getId())
                .map(PaymentRequestService::statusOf)
                .orElseGet(() -> new PaymentStatusResponse(requestStatus(request), null, null, null));
        auditService.success(merchant.merchantId(), AuditActions.PAYMENT_STATUS_QUERY,
                AuditActions.ENTITY_PAYMENT_REQUEST, request.getId(), "status=" + response.status());
        return response;
    }

    private String requestStatus(PaymentRequest request) {
        if (request.getStatus() == PaymentRequestStatus.EXPIRED
                || (request.getStatus() == PaymentRequestStatus.CREATED && request.isExpiredAt(clock.instant()))) {
            return PaymentRequestStatus.EXPIRED.name();
        }
        return PaymentRequestStatus.CREATED.name();
    }

    static PaymentStatusResponse statusOf(BankTransaction transaction) {
        return new PaymentStatusResponse(transaction.getStatus().name(),
                transaction.getGlobalTransactionId().toString(),
                PaymentTimestamps.format(transaction.getAcquirerTimestamp()), transaction.getMaskedPan());
    }

    private PaymentRequestResponse idempotent(BankMerchantPrincipal merchant, PaymentRequest existing,
            PaymentRequestType type, BigDecimal amount, String currency) {
        if (existing.getType() != type || existing.getAmount().compareTo(amount) != 0
                || !existing.getCurrency().equals(currency)) {
            throw reject(merchant, existing, "same STAN and pspTimestamp with different data",
                    new ApiException(HttpStatus.CONFLICT, "Zahtev sa istim STAN-om već postoji sa drugim podacima"));
        }
        return response(existing, handlers.get(existing.getType()));
    }

    private PaymentRequestResponse response(PaymentRequest request, PaymentRequestTypeHandler handler) {
        return new PaymentRequestResponse(request.getPaymentId(), handler.paymentUrl(request),
                PaymentTimestamps.format(request.getExpiresAt()));
    }

    private BigDecimal validAmount(BankMerchantPrincipal merchant, BigDecimal amount) {
        if (amount == null || amount.signum() <= 0 || amount.stripTrailingZeros().scale() > MAX_AMOUNT_SCALE
                || amount.setScale(MAX_AMOUNT_SCALE, java.math.RoundingMode.UNNECESSARY).precision() > MAX_AMOUNT_PRECISION) {
            throw reject(merchant, null, "invalid amount",
                    ApiException.badRequest("Iznos mora biti veći od nule, sa najviše 2 decimale"));
        }
        return amount;
    }

    private Instant validPspTimestamp(BankMerchantPrincipal merchant, String value) {
        Instant instant = parseInstant(value);
        if (instant == null) {
            throw reject(merchant, null, "invalid pspTimestamp",
                    ApiException.badRequest("pspTimestamp nije u ISO-8601 formatu"));
        }
        long diff = Math.abs(Duration.between(instant, clock.instant()).getSeconds());
        if (diff > securityProperties.timestampWindowSeconds()) {
            throw reject(merchant, null, "pspTimestamp outside allowed window",
                    ApiException.unauthorized("Neuspešna autentifikacija zahteva"));
        }
        return instant;
    }

    private static Instant parseInstant(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Instant.parse(value.trim());
        } catch (DateTimeParseException ex) {
            return null;
        }
    }

    private static PaymentRequestType parseType(String value) {
        if (value == null) {
            return null;
        }
        for (PaymentRequestType type : PaymentRequestType.values()) {
            if (type.name().equals(value)) {
                return type;
            }
        }
        return null;
    }

    private String newPaymentId() {
        byte[] bytes = new byte[properties.paymentIdBytes()];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private ApiException reject(BankMerchantPrincipal merchant, PaymentRequest request, String reason,
            ApiException ex) {
        auditService.failure(merchant.merchantId(), AuditActions.PAYMENT_REQUEST_REJECTED,
                AuditActions.ENTITY_PAYMENT_REQUEST, request == null ? null : request.getId(), reason);
        return ex;
    }
}
