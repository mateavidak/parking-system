package rs.ac.uns.ftn.sep.psp.plugin;

/**
 * Contract implemented by every payment method supported by the PSP. INTERNAL plugins
 * (CARD, QR) run inside the PSP backend, REMOTE plugins (PAYPAL, CRYPTO) delegate to a
 * separate service over HTTPS.
 */
public interface PaymentPlugin {

    /** Payment method code as stored in {@code payment_method.code}. */
    String code();

    InitiatePaymentResult initiate(InitiatePaymentCommand command);

    PluginPaymentStatus getStatus(PaymentStatusQuery query);

    RefundResult refund(RefundCommand command);
}
