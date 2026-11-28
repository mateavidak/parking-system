package rs.ac.uns.ftn.sep.psp.plugin;

/**
 * A payment method as registered in the {@code payment_method} table.
 */
public record RegisteredPaymentMethod(
        String code,
        String name,
        String pluginType,
        String baseUrl,
        boolean active) {

    public static final String INTERNAL = "INTERNAL";
    public static final String REMOTE = "REMOTE";

    public boolean isRemote() {
        return REMOTE.equals(pluginType);
    }
}
