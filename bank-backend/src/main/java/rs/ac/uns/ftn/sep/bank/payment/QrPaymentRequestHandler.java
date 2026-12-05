package rs.ac.uns.ftn.sep.bank.payment;

import java.security.SecureRandom;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import rs.ac.uns.ftn.sep.bank.domain.PaymentRequest;
import rs.ac.uns.ftn.sep.bank.domain.PaymentRequestType;
import rs.ac.uns.ftn.sep.bank.domain.QrPayment;
import rs.ac.uns.ftn.sep.bank.domain.QrPaymentStatus;
import rs.ac.uns.ftn.sep.bank.repository.AccountRepository;
import rs.ac.uns.ftn.sep.bank.repository.BankMerchantRepository;
import rs.ac.uns.ftn.sep.bank.repository.QrPaymentRepository;
import rs.ac.uns.ftn.sep.bank.service.CurrencyConverter;

@Component
public class QrPaymentRequestHandler implements PaymentRequestTypeHandler {
    private final String bankUrl;
    private final BankMerchantRepository merchants;
    private final AccountRepository accounts;
    private final QrPaymentRepository payments;
    private final CurrencyConverter converter;
    private final SecureRandom random = new SecureRandom();

    public QrPaymentRequestHandler(@Value("${app.services.bank-backend-url}") String bankUrl,
            BankMerchantRepository merchants, AccountRepository accounts, QrPaymentRepository payments,
            CurrencyConverter converter) {
        this.bankUrl = bankUrl.replaceFirst("/$", "");
        this.merchants = merchants;
        this.accounts = accounts;
        this.payments = payments;
        this.converter = converter;
    }

    @Override
    public PaymentRequestType type() {
        return PaymentRequestType.QR;
    }

    @Override
    public String paymentUrl(PaymentRequest request) {
        return bankUrl + "/pay/qr/" + request.getPaymentId();
    }

    @Override
    public void onCreated(PaymentRequest request) {
        var merchant = merchants.findById(request.getBankMerchantId()).orElseThrow();
        var account = accounts.findById(merchant.getAccountId()).orElseThrow();
        var conversion = converter.conversion(request.getAmount(), request.getCurrency(), "RSD");
        StringBuilder reference = new StringBuilder(24);
        for (int digit = 0; digit < 24; digit++) {
            reference.append(random.nextInt(10));
        }
        var payment = new QrPayment();
        payment.setPaymentRequestId(request.getId());
        payment.setPayload(IpsQr.create(account.getAccountNumber(), merchant.getName(), conversion.amount(),
                reference.toString()));
        payment.setAmountRsd(conversion.amount());
        payment.setExchangeRate(conversion.rate());
        payment.setStatus(QrPaymentStatus.CREATED);
        payments.save(payment);
    }
}
