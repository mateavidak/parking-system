package rs.ac.uns.ftn.sep.bank.payment;

import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import rs.ac.uns.ftn.sep.bank.config.CardBrandProperties.Brand;
import rs.ac.uns.ftn.sep.bank.config.CardFormProperties;
import rs.ac.uns.ftn.sep.bank.domain.Account;
import rs.ac.uns.ftn.sep.bank.domain.BankMerchant;
import rs.ac.uns.ftn.sep.bank.domain.BankTransaction;
import rs.ac.uns.ftn.sep.bank.domain.BankTransactionStatus;
import rs.ac.uns.ftn.sep.bank.domain.Card;
import rs.ac.uns.ftn.sep.bank.domain.PaymentRequest;
import rs.ac.uns.ftn.sep.bank.domain.PaymentRequestStatus;
import rs.ac.uns.ftn.sep.bank.domain.PaymentRequestType;
import rs.ac.uns.ftn.sep.bank.integration.PspCallbackClient;
import rs.ac.uns.ftn.sep.bank.payment.PaymentRequestDtos.PspCallback;
import rs.ac.uns.ftn.sep.bank.repository.AccountRepository;
import rs.ac.uns.ftn.sep.bank.repository.BankMerchantRepository;
import rs.ac.uns.ftn.sep.bank.repository.BankTransactionRepository;
import rs.ac.uns.ftn.sep.bank.repository.CardRepository;
import rs.ac.uns.ftn.sep.bank.repository.PaymentRequestRepository;
import rs.ac.uns.ftn.sep.bank.security.CvvCalculator;
import rs.ac.uns.ftn.sep.bank.security.PanProtector;
import rs.ac.uns.ftn.sep.bank.service.AuditActions;
import rs.ac.uns.ftn.sep.bank.service.AuditService;
import rs.ac.uns.ftn.sep.bank.service.CardBrandResolver;
import rs.ac.uns.ftn.sep.bank.service.CurrencyConverter;
import rs.ac.uns.ftn.sep.bank.service.CurrencyConverter.Conversion;
import rs.ac.uns.ftn.sep.bank.service.LuhnValidator;

/**
 * Card payment on the bank page (steps 4-6). One payment request allows exactly one attempt: the
 * request is locked (PESSIMISTIC_WRITE) and marked as used in the same DB transaction that stores
 * the outcome. All form rules are validated again on the server. Funds are reserved with one atomic
 * UPDATE, so concurrent payments from the same account never exceed the balance. The PAN, security
 * code, card holder name and expiry date are never logged or stored in plain text.
 */
@Service
public class CardPaymentService {

    private static final Logger log = LoggerFactory.getLogger(CardPaymentService.class);
    private static final Pattern EXPIRY = Pattern.compile("^(0[1-9]|1[0-2])/(\\d{2})$");
    private static final Pattern NAME = Pattern.compile("^[\\p{L} ]+$");
    private static final Pattern PAN_SEPARATORS = Pattern.compile("[ -]");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    private static final int PAN_MIN = 12;
    private static final int PAN_MAX = 19;
    private static final int CENTURY = 2000;

    private final PaymentRequestRepository requestRepository;
    private final BankTransactionRepository transactionRepository;
    private final BankMerchantRepository merchantRepository;
    private final CardRepository cardRepository;
    private final AccountRepository accountRepository;
    private final PanProtector panProtector;
    private final CvvCalculator cvvCalculator;
    private final CardBrandResolver brandResolver;
    private final CurrencyConverter currencyConverter;
    private final PaymentRequestExpirer expirer;
    private final PspCallbackClient callbackClient;
    private final AuditService auditService;
    private final CardFormProperties formProperties;
    private final Clock clock;
    private final TransactionTemplate tx;
    private final Pattern securityCode;

    public CardPaymentService(PaymentRequestRepository requestRepository,
            BankTransactionRepository transactionRepository, BankMerchantRepository merchantRepository,
            CardRepository cardRepository, AccountRepository accountRepository, PanProtector panProtector,
            CvvCalculator cvvCalculator, CardBrandResolver brandResolver, CurrencyConverter currencyConverter,
            PaymentRequestExpirer expirer, PspCallbackClient callbackClient, AuditService auditService,
            CardFormProperties formProperties, Clock clock, PlatformTransactionManager transactionManager) {
        this.requestRepository = requestRepository;
        this.transactionRepository = transactionRepository;
        this.merchantRepository = merchantRepository;
        this.cardRepository = cardRepository;
        this.accountRepository = accountRepository;
        this.panProtector = panProtector;
        this.cvvCalculator = cvvCalculator;
        this.brandResolver = brandResolver;
        this.currencyConverter = currencyConverter;
        this.expirer = expirer;
        this.callbackClient = callbackClient;
        this.auditService = auditService;
        this.formProperties = formProperties;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
        this.securityCode = Pattern.compile("^\\d{" + formProperties.securityCodeLength() + "}$");
    }

    public PaymentFormResult pay(String paymentId, CardForm form) {
        try {
            return tx.execute(status -> process(paymentId, form));
        } catch (RuntimeException ex) {
            // Never log the exception message or the form: only the type of the failure.
            log.error("Card payment failed unexpectedly: {}", ex.getClass().getName());
            return tx.execute(status -> recordError(paymentId));
        }
    }

    private PaymentFormResult process(String paymentId, CardForm form) {
        Optional<PaymentRequest> found = requestRepository.findByPaymentIdForUpdate(paymentId);
        if (found.isEmpty() || found.get().getType() != PaymentRequestType.CARD) {
            return PaymentFormResult.UNKNOWN;
        }
        PaymentRequest request = found.get();
        if (request.getStatus() != PaymentRequestStatus.CREATED || request.isAttemptUsed()) {
            auditService.failureInTransaction("customer", AuditActions.PAYMENT_FORM_REJECTED, AuditActions.ENTITY_PAYMENT_REQUEST,
                    request.getId(), "form already used (status=" + request.getStatus() + ")");
            return PaymentFormResult.NO_LONGER_VALID;
        }
        Instant now = clock.instant();
        if (request.isExpiredAt(now)) {
            expirer.expire(request);
            return PaymentFormResult.NO_LONGER_VALID;
        }
        request.setAttemptUsed(true);
        BankMerchant merchant = merchantRepository.findById(request.getBankMerchantId()).orElseThrow();
        BankTransaction transaction = newTransaction(request, merchant, now);
        authorize(request, form, transaction);
        request.setStatus(PaymentRequestStatus.COMPLETED);
        transactionRepository.save(transaction);
        complete(request, transaction);
        return PaymentFormResult.PROCESSED;
    }

    /** Unexpected failure: the attempt is used up, the outcome is ERROR and nothing is reserved. */
    private PaymentFormResult recordError(String paymentId) {
        Optional<PaymentRequest> found = requestRepository.findByPaymentIdForUpdate(paymentId);
        if (found.isEmpty()) {
            return PaymentFormResult.UNKNOWN;
        }
        PaymentRequest request = found.get();
        if (request.getStatus() != PaymentRequestStatus.CREATED) {
            return PaymentFormResult.NO_LONGER_VALID;
        }
        request.setAttemptUsed(true);
        request.setStatus(PaymentRequestStatus.COMPLETED);
        BankMerchant merchant = merchantRepository.findById(request.getBankMerchantId()).orElseThrow();
        BankTransaction transaction = newTransaction(request, merchant, clock.instant());
        transaction.setStatus(BankTransactionStatus.ERROR);
        transaction.setDeclineReason(DeclineReason.INTERNAL_ERROR.name());
        transactionRepository.save(transaction);
        complete(request, transaction);
        return PaymentFormResult.PROCESSED;
    }

    private void authorize(PaymentRequest request, CardForm form, BankTransaction transaction) {
        String pan = normalizePan(form.pan());
        if (pan == null || !LuhnValidator.isValid(pan)) {
            decline(transaction, DeclineReason.INVALID_CARD_DATA);
            return;
        }
        transaction.setMaskedPan(PanProtector.mask(pan));
        YearMonth expiry = parseExpiry(form.expiry());
        String holderName = normalizeName(form.cardHolderName());
        if (expiry == null || holderName == null || form.securityCode() == null
                || !securityCode.matcher(form.securityCode()).matches()) {
            decline(transaction, DeclineReason.INVALID_CARD_DATA);
            return;
        }
        Optional<Brand> brand = brandResolver.resolve(pan);
        if (brand.isEmpty()) {
            decline(transaction, DeclineReason.UNSUPPORTED_BRAND);
            return;
        }
        if (YearMonth.now(clock.withZone(ZoneOffset.UTC)).isAfter(expiry)) {
            decline(transaction, DeclineReason.EXPIRED_CARD);
            return;
        }
        Optional<Card> foundCard = cardRepository.findByPanHmac(panProtector.hmac(pan));
        if (foundCard.isEmpty()) {
            decline(transaction, DeclineReason.INVALID_CARD_DATA);
            return;
        }
        Card card = foundCard.get();
        transaction.setCardId(card.getId());
        transaction.setPayerAccountId(card.getAccountId());
        boolean expiryMatches = card.getExpiryMonth() == expiry.getMonthValue()
                && card.getExpiryYear() == expiry.getYear() - CENTURY;
        String cardName = normalizeName(card.getCardHolderName());
        boolean nameMatches = cardName != null
                && cardName.toLowerCase(Locale.ROOT).equals(holderName.toLowerCase(Locale.ROOT));
        if (!expiryMatches || !nameMatches) {
            decline(transaction, DeclineReason.INVALID_CARD_DATA);
            return;
        }
        if (!cvvCalculator.matches(pan, card.getExpiryMonth(), card.getExpiryYear(), form.securityCode())) {
            decline(transaction, DeclineReason.INVALID_CVV);
            return;
        }
        Account payer = accountRepository.findById(card.getAccountId()).orElseThrow();
        Conversion conversion;
        try {
            conversion = currencyConverter.conversion(request.getAmount(), request.getCurrency(), payer.getCurrency());
        } catch (CurrencyConverter.UnknownCurrencyException ex) {
            transaction.setStatus(BankTransactionStatus.ERROR);
            transaction.setDeclineReason(DeclineReason.UNKNOWN_EXCHANGE_RATE.name());
            return;
        }
        transaction.setDebitAmount(conversion.amount());
        transaction.setDebitCurrency(payer.getCurrency());
        transaction.setExchangeRate(conversion.rate());
        if (accountRepository.reserve(payer.getId(), conversion.amount()) == 1) {
            transaction.setStatus(BankTransactionStatus.RESERVED);
        } else {
            decline(transaction, DeclineReason.INSUFFICIENT_FUNDS);
        }
    }

    private BankTransaction newTransaction(PaymentRequest request, BankMerchant merchant, Instant now) {
        BankTransaction transaction = new BankTransaction();
        transaction.setGlobalTransactionId(UUID.randomUUID());
        transaction.setPaymentRequestId(request.getId());
        transaction.setPayeeAccountId(merchant.getAccountId());
        transaction.setAmount(request.getAmount());
        transaction.setCurrency(request.getCurrency());
        transaction.setAcquirerTimestamp(now);
        return transaction;
    }

    private void complete(PaymentRequest request, BankTransaction transaction) {
        String last4 = transaction.getMaskedPan() == null ? "-"
                : transaction.getMaskedPan().substring(transaction.getMaskedPan().length() - 4);
        String details = "status=" + transaction.getStatus()
                + (transaction.getDeclineReason() == null ? "" : " reason=" + transaction.getDeclineReason())
                + " last4=" + last4 + " amount=" + transaction.getAmount() + " " + transaction.getCurrency()
                + " gtid=" + transaction.getGlobalTransactionId();
        if (transaction.getStatus() == BankTransactionStatus.RESERVED) {
            auditService.successInTransaction("customer", AuditActions.CARD_PAYMENT, AuditActions.ENTITY_BANK_TRANSACTION,
                    transaction.getId(), details);
        } else {
            auditService.failureInTransaction("customer", AuditActions.CARD_PAYMENT, AuditActions.ENTITY_BANK_TRANSACTION,
                    transaction.getId(), details);
        }
        log.info("Card payment stan={} status={} reason={}", request.getStan(), transaction.getStatus(),
                transaction.getDeclineReason());
        callbackClient.sendAfterCommit(request.getBankMerchantId(), new PspCallback(request.getPaymentId(),
                request.getStan(), PaymentTimestamps.format(request.getPspTimestamp()),
                transaction.getStatus().name(), transaction.getGlobalTransactionId().toString(),
                PaymentTimestamps.format(transaction.getAcquirerTimestamp()), transaction.getMaskedPan()));
    }

    private static void decline(BankTransaction transaction, DeclineReason reason) {
        transaction.setStatus(BankTransactionStatus.DECLINED);
        transaction.setDeclineReason(reason.name());
    }

    static String normalizePan(String value) {
        if (value == null) {
            return null;
        }
        String pan = PAN_SEPARATORS.matcher(value.trim()).replaceAll("");
        return pan.length() >= PAN_MIN && pan.length() <= PAN_MAX && pan.chars().allMatch(Character::isDigit)
                ? pan
                : null;
    }

    static YearMonth parseExpiry(String value) {
        if (value == null) {
            return null;
        }
        Matcher matcher = EXPIRY.matcher(value.trim());
        if (!matcher.matches()) {
            return null;
        }
        return YearMonth.of(CENTURY + Integer.parseInt(matcher.group(2)), Integer.parseInt(matcher.group(1)));
    }

    /** Trimmed, multiple spaces collapsed; null when it is not 2-150 letters and spaces. */
    String normalizeName(String value) {
        if (value == null) {
            return null;
        }
        String name = WHITESPACE.matcher(value.trim()).replaceAll(" ");
        boolean valid = name.length() >= formProperties.holderNameMinLength()
                && name.length() <= formProperties.holderNameMaxLength() && NAME.matcher(name).matches();
        return valid ? name : null;
    }
}
