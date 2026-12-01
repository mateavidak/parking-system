package rs.ac.uns.ftn.sep.psp.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

import org.springframework.stereotype.Component;

import rs.ac.uns.ftn.sep.psp.config.SecurityProperties;

/** API key hashing: hex(HMAC-SHA256(PSP_API_KEY_PEPPER, apiKey)); the key itself is never stored. */
@Component
public class ApiKeyHasher {

    private static final String PREFIX = "pk_";
    private static final int KEY_BYTES = 32;

    private final SecureRandom random = new SecureRandom();
    private final HmacSigner signer;
    private final String pepper;

    public ApiKeyHasher(HmacSigner signer, SecurityProperties properties) {
        if (properties.apiKeyPepper() == null || properties.apiKeyPepper().isBlank()) {
            throw new IllegalStateException("PSP_API_KEY_PEPPER nije podešen");
        }
        this.signer = signer;
        this.pepper = properties.apiKeyPepper();
    }

    public String hash(String apiKey) {
        return signer.sign(pepper, apiKey);
    }

    public boolean matches(String apiKey, String storedHash) {
        if (apiKey == null || storedHash == null) {
            return false;
        }
        return MessageDigest.isEqual(hash(apiKey).getBytes(StandardCharsets.US_ASCII),
                storedHash.getBytes(StandardCharsets.US_ASCII));
    }

    /** New API key: "pk_" + 32 random bytes, Base64 URL-safe without padding. */
    public String generate() {
        byte[] bytes = new byte[KEY_BYTES];
        random.nextBytes(bytes);
        return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
