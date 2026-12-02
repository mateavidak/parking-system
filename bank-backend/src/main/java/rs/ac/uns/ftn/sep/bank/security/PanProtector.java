package rs.ac.uns.ftn.sep.bank.security;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

import org.springframework.stereotype.Component;

import rs.ac.uns.ftn.sep.bank.config.SecurityProperties;

/**
 * Protection of card numbers: envelope encryption for storage, an HMAC index for lookup, the last
 * 4 digits for display and the masked PAN (first 6 + last 4, Z5) for the PSP. Never logs the PAN.
 */
@Component
public class PanProtector {

    private static final int VISIBLE_PREFIX = 6;
    private static final int VISIBLE_SUFFIX = 4;
    private static final char MASK = '*';

    private final SecretCipher secretCipher;
    private final byte[] hmacKey;

    public PanProtector(SecretCipher secretCipher, SecurityProperties properties) {
        this.secretCipher = secretCipher;
        if (properties.panHmacKey() == null || properties.panHmacKey().isBlank()) {
            throw new IllegalStateException("BANK_PAN_HMAC_KEY nije podešen");
        }
        this.hmacKey = properties.panHmacKey().getBytes(StandardCharsets.UTF_8);
    }

    public String encrypt(String pan) {
        return secretCipher.encrypt(pan);
    }

    public String decrypt(String panEncrypted) {
        return secretCipher.decrypt(panEncrypted);
    }

    /** hex(HMAC-SHA256(pan-hmac-key, pan)), deterministic, used as a lookup index. */
    public String hmac(String pan) {
        return HexFormat.of().formatHex(HmacSigner.rawSign(hmacKey, pan));
    }

    public static String last4(String pan) {
        return pan.substring(pan.length() - VISIBLE_SUFFIX);
    }

    /** First 6 and last 4 digits, the rest replaced with '*' (e.g. 411111******1111). */
    public static String mask(String pan) {
        if (pan == null || pan.length() <= VISIBLE_PREFIX + VISIBLE_SUFFIX) {
            throw new IllegalArgumentException("PAN is too short to be masked");
        }
        return pan.substring(0, VISIBLE_PREFIX)
                + String.valueOf(MASK).repeat(pan.length() - VISIBLE_PREFIX - VISIBLE_SUFFIX)
                + last4(pan);
    }
}
