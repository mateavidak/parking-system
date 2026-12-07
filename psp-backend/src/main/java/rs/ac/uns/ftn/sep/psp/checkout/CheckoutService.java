package rs.ac.uns.ftn.sep.psp.checkout;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import rs.ac.uns.ftn.sep.psp.api.ApiException;
import rs.ac.uns.ftn.sep.psp.checkout.CheckoutDtos.CheckoutView;
import rs.ac.uns.ftn.sep.psp.checkout.CheckoutDtos.MethodView;
import rs.ac.uns.ftn.sep.psp.domain.Merchant;
import rs.ac.uns.ftn.sep.psp.domain.MerchantPaymentMethod;
import rs.ac.uns.ftn.sep.psp.domain.PspTransaction;
import rs.ac.uns.ftn.sep.psp.domain.PspTransactionStatus;
import rs.ac.uns.ftn.sep.psp.payment.MerchantMethodConfigs;
import rs.ac.uns.ftn.sep.psp.payment.PaymentAuditActions;
import rs.ac.uns.ftn.sep.psp.payment.PaymentPlugins;
import rs.ac.uns.ftn.sep.psp.payment.PaymentProviderException;
import rs.ac.uns.ftn.sep.psp.payment.PaymentReconciler;
import rs.ac.uns.ftn.sep.psp.payment.PaymentStatuses;
import rs.ac.uns.ftn.sep.psp.payment.PaymentTokens;
import rs.ac.uns.ftn.sep.psp.payment.PaymentTransactionRepository;
import rs.ac.uns.ftn.sep.psp.payment.StatusApplier;
import rs.ac.uns.ftn.sep.psp.plugin.InitiatePaymentCommand;
import rs.ac.uns.ftn.sep.psp.plugin.InitiatePaymentResult;
import rs.ac.uns.ftn.sep.psp.plugin.PaymentPlugin;
import rs.ac.uns.ftn.sep.psp.repository.MerchantPaymentMethodRepository;
import rs.ac.uns.ftn.sep.psp.repository.MerchantRepository;
import rs.ac.uns.ftn.sep.psp.service.AuditService;

/**
 * Checkout (public, protected by the one-time payment token). The customer only chooses a payment
 * method among those active for the merchant AND globally; what is being bought never changes. The
 * plugin is chosen only by method code from {@link PaymentPlugins}; there is no list of codes here.
 */
@Service
public class CheckoutService {

    private static final Logger log = LoggerFactory.getLogger(CheckoutService.class);
    private static final Pattern METHOD_CODE = Pattern.compile("^[A-Z0-9_]{1,30}$");
    private static final String CUSTOMER = "customer";
    static final String MERCHANT_SUSPENDED = "MERCHANT_SUSPENDED";
    static final String NOT_AVAILABLE = "Banka trenutno nije dostupna, pokušajte ponovo";
    static final String REJECTED_BY_BANK = "Banka je odbila zahtev za plaćanje.";

    private final PaymentTransactionRepository repository;
    private final MerchantRepository merchantRepository;
    private final MerchantPaymentMethodRepository methodRepository;
    private final PaymentTokens tokens;
    private final PaymentPlugins plugins;
    private final MerchantMethodConfigs configs;
    private final StatusApplier statusApplier;
    private final PaymentReconciler reconciler;
    private final AuditService auditService;
    private final Clock clock;
    private final TransactionTemplate tx;
    private final String pspBackendUrl;
    private final String pspFrontendUrl;

    public CheckoutService(PaymentTransactionRepository repository, MerchantRepository merchantRepository,
            MerchantPaymentMethodRepository methodRepository, PaymentTokens tokens, PaymentPlugins plugins,
            MerchantMethodConfigs configs, StatusApplier statusApplier, PaymentReconciler reconciler,
            AuditService auditService, Clock clock, PlatformTransactionManager transactionManager,
            @Value("${app.services.psp-backend-url}") String pspBackendUrl,
            @Value("${app.services.psp-frontend-url}") String pspFrontendUrl) {
        this.repository = repository;
        this.merchantRepository = merchantRepository;
        this.methodRepository = methodRepository;
        this.tokens = tokens;
        this.plugins = plugins;
        this.configs = configs;
        this.statusApplier = statusApplier;
        this.reconciler = reconciler;
        this.auditService = auditService;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
        this.pspBackendUrl = stripSlash(pspBackendUrl);
        this.pspFrontendUrl = stripSlash(pspFrontendUrl);
    }

    public CheckoutView view(String token) {
        PspTransaction transaction = usableTransaction(token);
        Merchant merchant = merchantRepository.findById(transaction.getMerchantId()).orElseThrow();
        List<MethodView> methods = activeMethods(transaction).stream()
                .map(m -> new MethodView(m.getPaymentMethod().getCode(), m.getPaymentMethod().getName()))
                .sorted(Comparator.comparing(MethodView::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
        return new CheckoutView(merchant.getName(), transaction.getMerchantOrderId().toString(),
                transaction.getAmount(), transaction.getCurrency(),
                transaction.getExpiresAt().truncatedTo(ChronoUnit.SECONDS).toString(), transaction.getStatus().name(),
                transaction.getPaymentMethodCode(), methods);
    }

    public String selectMethod(String token, String methodCode) {
        PspTransaction current = usableTransaction(token);
        if (methodCode == null || !METHOD_CODE.matcher(methodCode).matches()
                || activeMethods(current).stream().noneMatch(m -> m.getPaymentMethod().getCode().equals(methodCode))) {
            audit(false, current, "method not active: " + (methodCode == null ? "-" : sanitize(methodCode)));
            throw ApiException.badRequest("Izabrani način plaćanja nije dostupan");
        }
        Selection selection;
        try {
            selection = tx.execute(status -> selectLocked(token, methodCode));
        } catch (ApiException ex) {
            audit(false, current, methodCode + ": " + ex.getMessage());
            throw ex;
        }
        audit(true, current, selection.repeated()
                ? methodCode + " (repeated choice, same redirect)"
                : methodCode + " providerReference set, stan=" + selection.stan());
        return selection.redirectUrl();
    }

    private record Selection(String redirectUrl, boolean repeated, String stan) {
    }

    /** Runs with the transaction row locked, so two parallel clicks never start two payments. */
    private Selection selectLocked(String token, String methodCode) {
        PspTransaction transaction = repository.findByPaymentTokenHashForUpdate(tokens.hash(token))
                .orElseThrow(() -> ApiException.notFound("Nepoznat link za plaćanje"));
        if (transaction.getStatus() == PspTransactionStatus.PENDING) {
            if (methodCode.equals(transaction.getPaymentMethodCode())) {
                return new Selection(repository.findRedirectUrl(transaction.getId()), true, transaction.getStan());
            }
            throw ApiException.conflict("Plaćanje je već započeto");
        }
        if (transaction.getStatus() != PspTransactionStatus.CREATED) {
            throw conflictFor(transaction);
        }
        if (!clock.instant().isBefore(transaction.getExpiresAt())) {
            throw new ApiException(HttpStatus.GONE, "Link za plaćanje je istekao");
        }
        PaymentPlugin plugin = plugins.find(methodCode)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_IMPLEMENTED, "Način plaćanja još nije dostupan"));
        InitiatePaymentResult result;
        try {
            result = plugin.initiate(new InitiatePaymentCommand(transaction.getId(), transaction.getAmount(),
                    transaction.getCurrency(), configs.decrypt(transaction.getMerchantId(), methodCode),
                    pspBackendUrl + "/api/v1/plugin-callbacks/" + methodCode, transaction.getExpiresAt()));
        } catch (RuntimeException ex) {
            // The transaction stays CREATED (rollback): the customer can choose again or another method
            // (a new attempt gets a new STAN). The message goes to the audit as the reason.
            log.warn("Payment method {} could not be started for {}: {}", methodCode, transaction.getId(),
                    ex.getClass().getSimpleName());
            throw providerFailure(ex, transaction);
        }
        if (result == null || result.providerReference() == null || result.redirectUrl() == null) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, NOT_AVAILABLE);
        }
        transaction.setStatus(PspTransactionStatus.PENDING);
        transaction.setPaymentMethodCode(methodCode);
        transaction.setProviderReference(result.providerReference());
        transaction.setStan(result.stan());
        transaction.setPspTimestamp(result.pspTimestamp());
        // While PENDING, expires_at is the provider's deadline (e.g. the bank form): see PaymentReconciler.
        if (result.expiresAt() != null && result.expiresAt().isAfter(transaction.getExpiresAt())) {
            transaction.setExpiresAt(result.expiresAt());
        }
        repository.saveAndFlush(transaction);
        repository.updateRedirectUrl(transaction.getId(), result.redirectUrl());
        return new Selection(result.redirectUrl(), false, result.stan());
    }

    /**
     * Where the customer goes after the provider page. A PENDING transaction is first reconciled with
     * the provider; the status itself is never taken from the redirect and never put into the URL.
     */
    public URI bankReturn(String paymentId) {
        Optional<PspTransaction> found = paymentId == null || paymentId.length() > 255
                ? Optional.empty()
                : repository.findFirstByProviderReference(paymentId);
        if (found.isEmpty()) {
            return URI.create(pspFrontendUrl + "/pay/error");
        }
        PspTransaction transaction = found.get();
        if (transaction.getStatus() == PspTransactionStatus.PENDING) {
            reconciler.reconcile(transaction.getId());
            transaction = repository.findById(transaction.getId()).orElseThrow();
        }
        Merchant merchant = merchantRepository.findById(transaction.getMerchantId()).orElseThrow();
        Map<PspTransactionStatus, Function<Merchant, String>> targets = Map.of(
                PspTransactionStatus.SUCCESS, Merchant::getSuccessUrl,
                PspTransactionStatus.FAILED, Merchant::getFailedUrl,
                PspTransactionStatus.EXPIRED, Merchant::getFailedUrl);
        String base = targets.getOrDefault(transaction.getStatus(), Merchant::getErrorUrl).apply(merchant);
        String separator = base.contains("?") ? "&" : "?";
        return URI.create(base + separator + "merchantOrderId="
                + URLEncoder.encode(transaction.getMerchantOrderId().toString(), StandardCharsets.UTF_8));
    }

    /**
     * Transaction of a valid token that can still be paid; expires it on the fly when needed. A link of a
     * suspended merchant is refused and its transaction stays unchanged (it works again after activation).
     */
    private PspTransaction usableTransaction(String token) {
        if (!tokens.isWellFormed(token)) {
            throw ApiException.notFound("Nepoznat link za plaćanje");
        }
        PspTransaction transaction = repository.findByPaymentTokenHash(tokens.hash(token))
                .orElseThrow(() -> ApiException.notFound("Nepoznat link za plaćanje"));
        if (!merchantRepository.findById(transaction.getMerchantId()).orElseThrow().isActive()) {
            throw ApiException.forbidden("Prodavac trenutno ne prima plaćanja.").withProperty("code", MERCHANT_SUSPENDED);
        }
        Instant now = clock.instant();
        if (transaction.getStatus() == PspTransactionStatus.CREATED && !now.isBefore(transaction.getExpiresAt())) {
            statusApplier.apply(transaction.getId(), StatusApplier.StatusUpdate.of(PspTransactionStatus.EXPIRED),
                    CUSTOMER, "checkout: payment link expired");
            throw new ApiException(HttpStatus.GONE, "Link za plaćanje je istekao");
        }
        if (PaymentStatuses.isFinal(transaction.getStatus())) {
            throw conflictFor(transaction);
        }
        return transaction;
    }

    private static ApiException providerFailure(RuntimeException ex, PspTransaction transaction) {
        PaymentProviderException.Kind kind = ex instanceof PaymentProviderException provider
                ? provider.kind()
                : PaymentProviderException.Kind.UNAVAILABLE;
        return switch (kind) {
            case UNSUPPORTED_CURRENCY -> new ApiException(HttpStatus.UNPROCESSABLE_CONTENT,
                    "Izabrani način plaćanja nije podržan za valutu " + transaction.getCurrency() + ".");
            case REJECTED, NOT_FOUND -> new ApiException(HttpStatus.BAD_GATEWAY, REJECTED_BY_BANK);
            case UNAVAILABLE -> new ApiException(HttpStatus.SERVICE_UNAVAILABLE, NOT_AVAILABLE);
        };
    }

    private static ApiException conflictFor(PspTransaction transaction) {
        if (transaction.getStatus() == PspTransactionStatus.EXPIRED) {
            return new ApiException(HttpStatus.GONE, "Link za plaćanje je istekao");
        }
        return ApiException.conflict("Plaćanje je već obrađeno");
    }

    private List<MerchantPaymentMethod> activeMethods(PspTransaction transaction) {
        return methodRepository.findAllActiveForMerchant(transaction.getMerchantId());
    }

    private void audit(boolean success, PspTransaction transaction, String details) {
        if (success) {
            auditService.success(CUSTOMER, PaymentAuditActions.PAYMENT_METHOD_SELECTED,
                    PaymentAuditActions.ENTITY_TRANSACTION, transaction.getId(), details);
        } else {
            auditService.failure(CUSTOMER, PaymentAuditActions.PAYMENT_METHOD_SELECTION_FAILED,
                    PaymentAuditActions.ENTITY_TRANSACTION, transaction.getId(), details);
        }
    }

    private static String sanitize(String value) {
        String cleaned = value.replaceAll("[^A-Za-z0-9_-]", "?");
        return cleaned.length() > 30 ? cleaned.substring(0, 30) : cleaned;
    }

    private static String stripSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
