package rs.ac.uns.ftn.sep.psp.callback;

import org.springframework.http.HttpHeaders;

/**
 * Verifies and applies a provider callback for one payment method. Every handler is a Spring bean
 * keyed by {@link #code()}; a new payment method adds its own handler without changing this package.
 * A rejected callback throws {@code ApiException} (401 for an authentication failure).
 */
public interface PluginCallbackHandler {

    String code();

    void handle(HttpHeaders headers, String rawBody);
}
