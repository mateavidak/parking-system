package rs.ac.uns.ftn.sep.psp.config;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Per payment method config rules from {@code app.payment-method-config}. A method that is not
 * listed accepts an arbitrary JSON object.
 */
@ConfigurationProperties("app.payment-method-config")
public record PaymentMethodConfigProperties(
        List<String> maskedKeyFragments,
        int maxValueLength,
        int maxConfigLength,
        Map<String, MethodRules> methods) {

    public PaymentMethodConfigProperties {
        maskedKeyFragments = maskedKeyFragments == null ? List.of() : List.copyOf(maskedKeyFragments);
        methods = methods == null ? Map.of() : Map.copyOf(methods);
    }

    /** Required config fields for a method; an empty list means "any JSON object". */
    public List<String> requiredFields(String code) {
        MethodRules rules = methods.get(code);
        return rules == null || rules.requiredFields() == null ? List.of() : rules.requiredFields();
    }

    public boolean isMaskedKey(String key) {
        String lower = key.toLowerCase(Locale.ROOT);
        return maskedKeyFragments.stream().anyMatch(f -> lower.contains(f.toLowerCase(Locale.ROOT)));
    }

    public record MethodRules(List<String> requiredFields) {
    }
}
