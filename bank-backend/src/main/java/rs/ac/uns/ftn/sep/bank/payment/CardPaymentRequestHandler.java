package rs.ac.uns.ftn.sep.bank.payment;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import rs.ac.uns.ftn.sep.bank.domain.PaymentRequest;
import rs.ac.uns.ftn.sep.bank.domain.PaymentRequestType;

/** CARD: the customer enters card data on the bank page {BANK_BACKEND_URL}/pay/{paymentId}. */
@Component
public class CardPaymentRequestHandler implements PaymentRequestTypeHandler {

    private final String bankBackendUrl;

    public CardPaymentRequestHandler(@Value("${app.services.bank-backend-url}") String bankBackendUrl) {
        this.bankBackendUrl = bankBackendUrl.endsWith("/")
                ? bankBackendUrl.substring(0, bankBackendUrl.length() - 1)
                : bankBackendUrl;
    }

    @Override
    public PaymentRequestType type() {
        return PaymentRequestType.CARD;
    }

    @Override
    public String paymentUrl(PaymentRequest request) {
        return bankBackendUrl + "/pay/" + request.getPaymentId();
    }
}
