package rs.ac.uns.ftn.sep.bank.security;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Locale;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.stereotype.Component;

/** HMAC-SHA256 signatures as lower-case hex strings (Z2), compared in constant time. */
@Component
public class HmacSigner {

    private static final String ALGORITHM = "HmacSHA256";

    public String sign(String key, String message) {
        return HexFormat.of().formatHex(rawSign(key.getBytes(StandardCharsets.UTF_8), message));
    }

    public boolean verify(String key, String message, String signatureHex) {
        if (key == null || message == null || signatureHex == null) {
            return false;
        }
        byte[] expected = sign(key, message).getBytes(StandardCharsets.US_ASCII);
        byte[] actual = signatureHex.trim().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.US_ASCII);
        return MessageDigest.isEqual(expected, actual);
    }

    static byte[] rawSign(byte[] key, String message) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(key, ALGORITHM));
            return mac.doFinal(message.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("HMAC-SHA256 is not available", ex);
        }
    }
}
