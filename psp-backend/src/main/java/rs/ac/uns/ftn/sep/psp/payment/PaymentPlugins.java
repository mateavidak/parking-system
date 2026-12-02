package rs.ac.uns.ftn.sep.psp.payment;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.stereotype.Component;

import rs.ac.uns.ftn.sep.psp.plugin.PaymentPlugin;

/**
 * Implemented payment plugins: every Spring bean implementing {@link PaymentPlugin}, keyed by
 * {@code code()}. A plugin is added by adding a bean; nothing here (or in callers) lists codes.
 */
@Component
public class PaymentPlugins {

    private final Map<String, PaymentPlugin> byCode;

    public PaymentPlugins(List<PaymentPlugin> plugins) {
        Map<String, PaymentPlugin> map = new HashMap<>();
        for (PaymentPlugin plugin : plugins) {
            if (map.put(plugin.code(), plugin) != null) {
                throw new IllegalStateException("Two payment plugins with code " + plugin.code());
            }
        }
        this.byCode = Map.copyOf(map);
    }

    public Optional<PaymentPlugin> find(String code) {
        return code == null ? Optional.empty() : Optional.ofNullable(byCode.get(code));
    }
}
