package rs.ac.uns.ftn.sep.bank.security;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import org.springframework.stereotype.Component;

import rs.ac.uns.ftn.sep.bank.config.CardFormProperties;
import rs.ac.uns.ftn.sep.bank.config.SecurityProperties;

/**
 * Security code (CVV) derived from the card data: h = HMAC-SHA256(cvv-key, pan + MM + YY), the
 * last N decimal digits of h as an unsigned number (N = {@code app.card-form.security-code-length}).
 * The code is never stored and never logged; it is only computed and compared in constant time.
 */
@Component
public class CvvCalculator {

    private final byte[] key;
    private final int length;

    public CvvCalculator(SecurityProperties properties, CardFormProperties formProperties) {
        if (properties.cvvKey() == null || properties.cvvKey().isBlank()) {
            throw new IllegalStateException("BANK_CVV_KEY nije podešen");
        }
        this.key = properties.cvvKey().getBytes(StandardCharsets.UTF_8);
        this.length = formProperties.securityCodeLength();
    }

    /** @param month 1-12, @param year two-digit year (e.g. 29) */
    public String cvv(String pan, int month, int year) {
        String message = pan + twoDigits(month) + twoDigits(year);
        String decimal = new BigInteger(1, HmacSigner.rawSign(key, message)).toString();
        String padded = "0".repeat(Math.max(0, length - decimal.length())) + decimal;
        return padded.substring(padded.length() - length);
    }

    /** Constant-time comparison of the entered code with the computed one. */
    public boolean matches(String pan, int month, int year, String entered) {
        if (entered == null) {
            return false;
        }
        byte[] expected = cvv(pan, month, year).getBytes(StandardCharsets.US_ASCII);
        byte[] actual = entered.getBytes(StandardCharsets.US_ASCII);
        return MessageDigest.isEqual(expected, actual);
    }

    private static String twoDigits(int value) {
        return String.format(java.util.Locale.ROOT, "%02d", value % 100);
    }
}
