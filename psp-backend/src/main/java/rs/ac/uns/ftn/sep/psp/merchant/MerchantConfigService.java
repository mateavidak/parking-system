package rs.ac.uns.ftn.sep.psp.merchant;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import rs.ac.uns.ftn.sep.psp.api.ApiException;
import rs.ac.uns.ftn.sep.psp.config.PaymentMethodConfigProperties;
import rs.ac.uns.ftn.sep.psp.security.SecretCipher;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Validation, masking and encryption of merchant payment method configs. The rules come from
 * {@code app.payment-method-config}; there is no per-code logic in the code.
 */
@Component
public class MerchantConfigService {

    public static final String MASK = "••••";
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {
    };

    private final PaymentMethodConfigProperties rules;
    private final SecretCipher secretCipher;
    private final JsonMapper jsonMapper;

    public MerchantConfigService(PaymentMethodConfigProperties rules, SecretCipher secretCipher,
            JsonMapper jsonMapper) {
        this.rules = rules;
        this.secretCipher = secretCipher;
        this.jsonMapper = jsonMapper;
    }

    public List<String> requiredFields(String code) {
        return rules.requiredFields(code);
    }

    /**
     * Validates the new config against the method rules and returns it encrypted. A masked value
     * ({@value #MASK}) keeps the previously stored value of that key.
     */
    public String validateAndEncrypt(String code, Map<String, Object> config, String previousEncrypted) {
        Map<String, Object> previous = previousEncrypted == null ? Map.of() : decrypt(previousEncrypted);
        Map<String, Object> merged = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : config.entrySet()) {
            Object value = entry.getValue();
            if (MASK.equals(value) && previous.containsKey(entry.getKey())) {
                value = previous.get(entry.getKey());
            }
            merged.put(entry.getKey(), value);
        }
        List<String> errors = new ArrayList<>();
        for (String field : rules.requiredFields(code)) {
            Object value = merged.get(field);
            if (value == null || (value instanceof String s && s.isBlank())) {
                errors.add("Polje " + field + " je obavezno");
            }
        }
        for (Map.Entry<String, Object> entry : merged.entrySet()) {
            if (entry.getKey().isBlank() || entry.getKey().length() > 100) {
                errors.add("Neispravan naziv polja");
            }
            if (entry.getValue() instanceof String s && s.length() > rules.maxValueLength()) {
                errors.add("Polje " + entry.getKey() + " može imati najviše " + rules.maxValueLength() + " karaktera");
            }
        }
        String json = jsonMapper.writeValueAsString(merged);
        if (json.length() > rules.maxConfigLength()) {
            errors.add("Podešavanja su prevelika");
        }
        if (!errors.isEmpty()) {
            throw ApiException.badRequest("Podešavanja načina plaćanja nisu ispravna", errors);
        }
        return secretCipher.encrypt(json);
    }

    /** Decrypted config with secret-like keys (key, secret, password) replaced by the mask. */
    public Map<String, Object> masked(String encrypted) {
        if (encrypted == null) {
            return null;
        }
        return mask(decrypt(encrypted));
    }

    private Map<String, Object> decrypt(String encrypted) {
        return jsonMapper.readValue(secretCipher.decrypt(encrypted), MAP_TYPE);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> mask(Map<String, Object> config) {
        Map<String, Object> result = new LinkedHashMap<>();
        config.forEach((key, value) -> {
            if (rules.isMaskedKey(key)) {
                result.put(key, MASK);
            } else if (value instanceof Map<?, ?> nested) {
                result.put(key, mask((Map<String, Object>) nested));
            } else {
                result.put(key, value);
            }
        });
        return result;
    }
}
