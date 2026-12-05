package rs.ac.uns.ftn.sep.psp.plugin.card;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import rs.ac.uns.ftn.sep.psp.domain.PspTransactionStatus;
import rs.ac.uns.ftn.sep.psp.plugin.InitiatePaymentCommand;
import rs.ac.uns.ftn.sep.psp.plugin.InitiatePaymentResult;
import rs.ac.uns.ftn.sep.psp.plugin.PaymentPlugin;
import rs.ac.uns.ftn.sep.psp.plugin.PaymentStatusQuery;
import rs.ac.uns.ftn.sep.psp.plugin.PluginPaymentStatus;
import rs.ac.uns.ftn.sep.psp.plugin.RefundCommand;
import rs.ac.uns.ftn.sep.psp.plugin.RefundResult;
import tools.jackson.databind.json.JsonMapper;

/** Bank-hosted checkout and status queries for CARD and QR. */
final class BankPaymentPlugin implements PaymentPlugin {

    private final String code;

    private final BankApiClient bankApiClient;
    private final StanGenerator stanGenerator;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    BankPaymentPlugin(String code, BankApiClient bankApiClient, StanGenerator stanGenerator,
            JsonMapper jsonMapper, Clock clock) {
        this.code = code;
        this.bankApiClient = bankApiClient;
        this.stanGenerator = stanGenerator;
        this.jsonMapper = jsonMapper;
        this.clock = clock;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public InitiatePaymentResult initiate(InitiatePaymentCommand command) {
        BankPaymentCredentials config = BankPaymentCredentials.parse(command.merchantMethodConfig(), jsonMapper);
        String stan = stanGenerator.next();
        Instant pspTimestamp = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        BankApiClient.CreatedPaymentRequest created = bankApiClient.createPaymentRequest(config, code, command.amount(),
                command.currency(), stan, pspTimestamp.toString());
        return new InitiatePaymentResult(created.paymentId(), created.paymentUrl(), created.expiresAt(), stan,
                pspTimestamp);
    }

    @Override
    public PluginPaymentStatus getStatus(PaymentStatusQuery query) {
        BankPaymentCredentials config = BankPaymentCredentials.parse(query.merchantMethodConfig(), jsonMapper);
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
