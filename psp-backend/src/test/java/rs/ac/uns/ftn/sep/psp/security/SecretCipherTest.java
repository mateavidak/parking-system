package rs.ac.uns.ftn.sep.psp.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Base64;

import org.junit.jupiter.api.Test;

class SecretCipherTest {

    private static final String MASTER_KEY = "ZGV2LXBzcC1tYXN0ZXIta2V5LTMyLWJ5dGVzLWxvbmc=";
    private static final String OTHER_KEY = Base64.getEncoder().encodeToString(new byte[32]);

    private final SecretCipher cipher = new SecretCipher(MASTER_KEY);

    @Test
    void encryptThenDecryptReturnsOriginal() {
        String secret = "{\"bankHmacKey\":\"tajna-čćž\"}";
        assertThat(cipher.decrypt(cipher.encrypt(secret))).isEqualTo(secret);
    }

    @Test
    void sameValueEncryptsDifferentlyEachTime() {
        assertThat(cipher.encrypt("value")).isNotEqualTo(cipher.encrypt("value"));
    }

    @Test
    void storedFormatIsVersionedEnvelope() {
        String stored = cipher.encrypt("value");
        assertThat(stored).matches("^v1:[A-Za-z0-9+/=]+:[A-Za-z0-9+/=]+$");
        String[] parts = stored.split(":");
        // IV (12) + encrypted DEK (32) + tag (16)
        assertThat(Base64.getDecoder().decode(parts[1])).hasSize(60);
        assertThat(stored).doesNotContain("value");
    }

    @Test
    void tamperedValueIsRejected() {
        String stored = cipher.encrypt("value");
        String[] parts = stored.split(":");
        byte[] data = Base64.getDecoder().decode(parts[2]);
        data[data.length - 1] ^= 1;
        String tampered = parts[0] + ":" + parts[1] + ":" + Base64.getEncoder().encodeToString(data);
        assertThatThrownBy(() -> cipher.decrypt(tampered)).isInstanceOf(SecretCipher.SecretCipherException.class);
    }

    @Test
    void tamperedDataKeyIsRejected() {
        String stored = cipher.encrypt("value");
        String[] parts = stored.split(":");
        byte[] dek = Base64.getDecoder().decode(parts[1]);
        dek[20] ^= 1;
        String tampered = parts[0] + ":" + Base64.getEncoder().encodeToString(dek) + ":" + parts[2];
        assertThatThrownBy(() -> cipher.decrypt(tampered)).isInstanceOf(SecretCipher.SecretCipherException.class);
    }

    @Test
    void wrongMasterKeyIsRejected() {
        String stored = cipher.encrypt("value");
        SecretCipher other = new SecretCipher(OTHER_KEY);
        assertThatThrownBy(() -> other.decrypt(stored)).isInstanceOf(SecretCipher.SecretCipherException.class);
    }

    @Test
    void malformedRecordIsRejected() {
        assertThatThrownBy(() -> cipher.decrypt("plain text")).isInstanceOf(SecretCipher.SecretCipherException.class);
        assertThatThrownBy(() -> cipher.decrypt("v2:a:b")).isInstanceOf(SecretCipher.SecretCipherException.class);
    }

    @Test
    void masterKeyMustBe32Bytes() {
        String shortKey = Base64.getEncoder().encodeToString(new byte[16]);
        assertThatThrownBy(() -> new SecretCipher(shortKey)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new SecretCipher("not base64!")).isInstanceOf(IllegalStateException.class);
    }
}
