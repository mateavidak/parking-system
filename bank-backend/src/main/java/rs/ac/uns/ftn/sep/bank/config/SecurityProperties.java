package rs.ac.uns.ftn.sep.bank.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Keys and request authentication rules ({@code app.security}). Values are never logged. */
@ConfigurationProperties("app.security")
public record SecurityProperties(
        String masterKey,
        String panHmacKey,
        String cvvKey,
        long timestampWindowSeconds,
        int maxBodyBytes) {

    @Override
    public String toString() {
        return "SecurityProperties[timestampWindowSeconds=" + timestampWindowSeconds + "]";
    }
}
