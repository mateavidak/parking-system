package rs.ac.uns.ftn.sep.psp.security;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;

import org.springframework.stereotype.Component;

/** Generates merchant shared secrets and temporary passwords with {@link SecureRandom}. */
@Component
public class SecretGenerator {

    private static final int SHARED_SECRET_BYTES = 32;
    private static final int TEMPORARY_PASSWORD_LENGTH = 16;
    // Ambiguous characters (0/O, 1/l/I) are left out so the password can be retyped safely.
    private static final String UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final String LOWER = "abcdefghijkmnopqrstuvwxyz";
    private static final String DIGITS = "23456789";
    private static final String SPECIAL = "!@#$%^&*-_=+?";
    private static final String ALL = UPPER + LOWER + DIGITS + SPECIAL;

    private final SecureRandom random = new SecureRandom();

    public String sharedSecret() {
        byte[] bytes = new byte[SHARED_SECRET_BYTES];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** 16 characters with at least one upper case, lower case, digit and special character. */
    public String temporaryPassword() {
        List<Character> chars = new ArrayList<>(TEMPORARY_PASSWORD_LENGTH);
        chars.add(pick(UPPER));
        chars.add(pick(LOWER));
        chars.add(pick(DIGITS));
        chars.add(pick(SPECIAL));
        while (chars.size() < TEMPORARY_PASSWORD_LENGTH) {
            chars.add(pick(ALL));
        }
        Collections.shuffle(chars, random);
        StringBuilder sb = new StringBuilder(TEMPORARY_PASSWORD_LENGTH);
        chars.forEach(sb::append);
        return sb.toString();
    }

    /** Random string of the given length from the alphabet (e.g. merchant code suffix). */
    public String randomString(String alphabet, int length) {
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append(pick(alphabet));
        }
        return sb.toString();
    }

    private char pick(String alphabet) {
        return alphabet.charAt(random.nextInt(alphabet.length()));
    }
}
