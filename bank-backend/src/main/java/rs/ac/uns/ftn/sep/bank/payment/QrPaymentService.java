package rs.ac.uns.ftn.sep.bank.payment;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import rs.ac.uns.ftn.sep.bank.api.ApiException;
import rs.ac.uns.ftn.sep.bank.domain.Account;
import rs.ac.uns.ftn.sep.bank.domain.AccountOwnerType;
import rs.ac.uns.ftn.sep.bank.domain.BankTransaction;
import rs.ac.uns.ftn.sep.bank.domain.BankTransactionStatus;
import rs.ac.uns.ftn.sep.bank.domain.PaymentRequest;
import rs.ac.uns.ftn.sep.bank.domain.PaymentRequestStatus;
import rs.ac.uns.ftn.sep.bank.domain.QrPayment;
import rs.ac.uns.ftn.sep.bank.domain.QrPaymentStatus;
import rs.ac.uns.ftn.sep.bank.integration.PspCallbackClient;
import rs.ac.uns.ftn.sep.bank.payment.PaymentRequestDtos.PspCallback;
import rs.ac.uns.ftn.sep.bank.repository.AccountRepository;
import rs.ac.uns.ftn.sep.bank.repository.BankMerchantRepository;
import rs.ac.uns.ftn.sep.bank.repository.BankTransactionRepository;
import rs.ac.uns.ftn.sep.bank.repository.PaymentRequestRepository;
import rs.ac.uns.ftn.sep.bank.repository.QrPaymentRepository;
import rs.ac.uns.ftn.sep.bank.service.AuditActions;
import rs.ac.uns.ftn.sep.bank.service.AuditService;
import rs.ac.uns.ftn.sep.bank.service.CurrencyConverter;

@Service
public class QrPaymentService {
    private final QrPaymentRepository payments;
    private final PaymentRequestRepository requests;
    private final BankTransactionRepository transactions;
    private final BankMerchantRepository merchants;
    private final AccountRepository accounts;
    private final CurrencyConverter converter;
    private final PspCallbackClient callbacks;
    private final AuditService audit;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    public QrPaymentService(QrPaymentRepository payments, PaymentRequestRepository requests,
            BankTransactionRepository transactions, BankMerchantRepository merchants, AccountRepository accounts,
            CurrencyConverter converter, PspCallbackClient callbacks, AuditService audit, JdbcTemplate jdbc,
            Clock clock) {
        this.payments = payments;
        this.requests = requests;
        this.transactions = transactions;
        this.merchants = merchants;
        this.accounts = accounts;
        this.converter = converter;
        this.callbacks = callbacks;
        this.audit = audit;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    public Account payer(String username) {
        return jdbc.query("SELECT account_id FROM bank_mobile_user WHERE username = ?",
                (row, index) -> row.getObject(1, UUID.class), username).stream()
                .findFirst().flatMap(accounts::findById)
                .filter(account -> account.getOwnerType() == AccountOwnerType.CUSTOMER)
                .orElseThrow(() -> ApiException.unauthorized("Račun korisnika nije dostupan"));
    }

    public Preview preview(String payload) {
        QrPayment qr = findQr(payload);
        PaymentRequest request = requests.findById(qr.getPaymentRequestId()).orElseThrow();
        requireAvailable(request);
        String recipient = merchants.findById(request.getBankMerchantId()).orElseThrow().getName();
        return new Preview(recipient, qr.getAmountRsd(), "RSD");
    }

    @Transactional
    public Receipt pay(String username, String payload) {
        return complete(username, payload, false);
    }

    @Transactional
    public Receipt cancel(String username, String payload) {
        return complete(username, payload, true);
    }

    private Receipt complete(String username, String payload, boolean cancelled) {
        Account payer = payer(username);
        QrPayment qr = findQr(payload);
        PaymentRequest request = requests.findByIdForUpdate(qr.getPaymentRequestId()).orElseThrow();
        if (request.getStatus() == PaymentRequestStatus.COMPLETED) {
            return transactions.findByPaymentRequestId(request.getId())
                    .filter(transaction -> payer.getId().equals(transaction.getPayerAccountId()))
                    .map(QrPaymentService::receipt)
                    .orElseThrow(QrPaymentService::unavailable);
        }
        requireAvailable(request);
        var merchant = merchants.findById(request.getBankMerchantId()).orElseThrow();
        BankTransaction transaction = new BankTransaction();
        transaction.setGlobalTransactionId(UUID.randomUUID());
        transaction.setPaymentRequestId(request.getId());
        transaction.setPayerAccountId(payer.getId());
        transaction.setPayeeAccountId(merchant.getAccountId());
        transaction.setAmount(request.getAmount());
        transaction.setCurrency(request.getCurrency());
        transaction.setAcquirerTimestamp(clock.instant());
        boolean reserved = false;
        if (!cancelled) {
            var debit = converter.conversion(qr.getAmountRsd(), "RSD", payer.getCurrency());
            transaction.setDebitAmount(debit.amount());
            transaction.setDebitCurrency(payer.getCurrency());
            transaction.setExchangeRate(debit.rate());
            reserved = debit.amount().signum() > 0 && accounts.reserve(payer.getId(), debit.amount()) == 1;
        }
        transaction.setStatus(reserved ? BankTransactionStatus.RESERVED : BankTransactionStatus.DECLINED);
        if (reserved) {
            qr.setStatus(QrPaymentStatus.PAID);
            qr.setPaidByAccountId(payer.getId());
        } else {
            qr.setStatus(QrPaymentStatus.DECLINED);
            transaction.setDeclineReason((cancelled ? DeclineReason.CUSTOMER_CANCELLED
                    : DeclineReason.INSUFFICIENT_FUNDS).name());
        }
        request.setAttemptUsed(true);
        request.setStatus(PaymentRequestStatus.COMPLETED);
        transactions.save(transaction);

        String details = "status=" + transaction.getStatus() + " gtid=" + transaction.getGlobalTransactionId();
        if (reserved) {
            audit.successInTransaction(username, "QR_PAYMENT", AuditActions.ENTITY_BANK_TRANSACTION,
                    transaction.getId(), details);
        } else {
            audit.failureInTransaction(username, "QR_PAYMENT", AuditActions.ENTITY_BANK_TRANSACTION,
                    transaction.getId(), details);
        }
        callbacks.sendAfterCommit(request.getBankMerchantId(), request.getType(),
                new PspCallback(request.getPaymentId(), request.getStan(),
                        PaymentTimestamps.format(request.getPspTimestamp()), transaction.getStatus().name(),
                        transaction.getGlobalTransactionId().toString(),
                        PaymentTimestamps.format(transaction.getAcquirerTimestamp()), null));
        return receipt(transaction);
    }

    private QrPayment findQr(String payload) {
        IpsQr.validate(payload);
        return payments.findByPayload(payload).orElseThrow(() -> ApiException.notFound("QR nalog nije pronađen"));
    }

    private void requireAvailable(PaymentRequest request) {
        if (request.getStatus() != PaymentRequestStatus.CREATED || request.isAttemptUsed()
                || request.isExpiredAt(clock.instant())) {
            throw unavailable();
        }
    }

    private static ApiException unavailable() {
        return new ApiException(HttpStatus.GONE, "QR nalog je već iskorišćen ili je istekao");
    }

    private static Receipt receipt(BankTransaction transaction) {
        return new Receipt(transaction.getStatus().name(), transaction.getGlobalTransactionId());
    }

    public record Preview(String recipient, BigDecimal amount, String currency) {
    }

    public record Receipt(String status, UUID transactionId) {
    }
}
