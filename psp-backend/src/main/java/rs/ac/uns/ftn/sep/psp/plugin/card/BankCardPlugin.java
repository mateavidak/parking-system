package rs.ac.uns.ftn.sep.psp.plugin.card;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.springframework.stereotype.Component;

import rs.ac.uns.ftn.sep.psp.domain.PspTransactionStatus;
import rs.ac.uns.ftn.sep.psp.plugin.InitiatePaymentCommand;
import rs.ac.uns.ftn.sep.psp.plugin.InitiatePaymentResult;
import rs.ac.uns.ftn.sep.psp.plugin.PaymentPlugin;
import rs.ac.uns.ftn.sep.psp.plugin.PaymentStatusQuery;
import rs.ac.uns.ftn.sep.psp.plugin.PluginPaymentStatus;
import rs.ac.uns.ftn.sep.psp.plugin.RefundCommand;
import rs.ac.uns.ftn.sep.psp.plugin.RefundResult;
import tools.jackson.databind.json.JsonMapper;

/**
 * CARD: payment with a card on the page of the acquirer bank (steps 2-6, Z5). The PSP never sees
 * the card number or the security code; it only gets the masked PAN from the bank.
 */
@Component
public class BankCardPlugin implements PaymentPlugin {

    public static final String CODE = "CARD";

    private final BankApiClient bankApiClient;
    private final StanGenerator stanGenerator;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    BankCardPlugin(BankApiClient bankApiClient, StanGenerator stanGenerator, JsonMapper jsonMapper, Clock clock) {
        this.bankApiClient = bankApiClient;
        this.stanGenerator = stanGenerator;
        this.jsonMapper = jsonMapper;
        this.clock = clock;
    }

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public InitiatePaymentResult initiate(InitiatePaymentCommand command) {
        BankCardConfig config = BankCardConfig.parse(command.merchantMethodConfig(), jsonMapper);
        String stan = stanGenerator.next();
        Instant pspTimestamp = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        BankApiClient.CreatedPaymentRequest created = bankApiClient.createPaymentRequest(config, command.amount(),
                command.currency(), stan, pspTimestamp.toString());
        return new InitiatePaymentResult(created.paymentId(), created.paymentUrl(), created.expiresAt(), stan,
                pspTimestamp);
    }

    @Override
    public PluginPaymentStatus getStatus(PaymentStatusQuery query) {
        BankCardConfig config = BankCardConfig.parse(query.merchantMethodConfig(), jsonMapper);
        BankApiClient.BankStatus status = bankApiClient.status(config, query.stan(), query.pspTimestamp().toString());
        PspTransactionStatus mapped = BankStatusMapper.toPsp(status.status());
        return new PluginPaymentStatus(query.providerReference(), mapped == null ? null : mapped.name(),
                status.globalTransactionId(), status.acquirerTimestamp(), status.maskedPan());
    }

    @Override
    public RefundResult refund(RefundCommand command) {
        throw new UnsupportedOperationException("Refundacija se implementira u KO");
    }
}
