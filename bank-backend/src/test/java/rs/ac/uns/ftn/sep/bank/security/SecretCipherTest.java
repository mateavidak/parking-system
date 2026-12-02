package rs.ac.uns.ftn.sep.bank.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Base64;

import org.junit.jupiter.api.Test;

class SecretCipherTest {

    static final String DEV_KEY = "ZGV2LWJhbmstbWFzdGVyLWtleS0zMmJ5dGVzLWxvbmc=";

    private final SecretCipher cipher = new SecretCipher(DEV_KEY);

    @Test
    void roundTripUsesEnvelopeFormat() {
        String stored = cipher.encrypt("tajna-vrednost");
        assertThat(stored).startsWith("v1:").doesNotContain("tajna");
        String[] parts = stored.split(":");
        assertThat(parts).hasSize(3);
        // IV (12) + encrypted DEK (32) + tag (16)
        assertThat(Base64.getDecoder().decode(parts[1])).hasSize(60);
        assertThat(cipher.decrypt(stored)).isEqualTo("tajna-vrednost");
    }

    @Test
    void sameValueEncryptsDifferently() {
        assertThat(cipher.encrypt("x")).isNotEqualTo(cipher.encrypt("x"));
    }

    @Test
    void tamperedValueIsRejected() {
        String stored = cipher.encrypt("vrednost");
        String tampered = stored.substring(0, stored.length() - 2) + (stored.endsWith("A") ? "BB" : "AA");
        assertThatThrownBy(() -> cipher.decrypt(tampered)).isInstanceOf(SecretCipher.SecretCipherException.class);
    }

    @Test
    void otherMasterKeyCannotDecrypt() {
        SecretCipher other = new SecretCipher(Base64.getEncoder().encodeToString(new byte[32]));
        String stored = cipher.encrypt("vrednost");
        assertThatThrownBy(() -> other.decrypt(stored)).isInstanceOf(SecretCipher.SecretCipherException.class);
    }

    @Test
    void wrongKeyLengthPreventsStartup() {
        assertThatThrownBy(() -> new SecretCipher(Base64.getEncoder().encodeToString(new byte[16])))
                .isInstanceOf(IllegalStateException.class);
    }
}
