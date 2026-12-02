package rs.ac.uns.ftn.sep.bank.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import rs.ac.uns.ftn.sep.bank.config.SecurityProperties;

class PanProtectorTest {

    private static final String PAN = "4111111111111111";

    private final PanProtector protector = new PanProtector(new SecretCipher(SecretCipherTest.DEV_KEY),
            new SecurityProperties(SecretCipherTest.DEV_KEY, "dev-bank-pan-hmac-key-0123456789", "cvv", 300, 1024));

    @Test
    void encryptedPanIsNotReadable() {
        String stored = protector.encrypt(PAN);
        assertThat(stored).startsWith("v1:").doesNotContain(PAN).doesNotContain("1111");
        assertThat(protector.decrypt(stored)).isEqualTo(PAN);
    }

    @Test
    void hmacIsDeterministicHex() {
        assertThat(protector.hmac(PAN)).isEqualTo(protector.hmac(PAN)).hasSize(64).matches("[0-9a-f]{64}")
                .doesNotContain(PAN);
        assertThat(protector.hmac(PAN)).isNotEqualTo(protector.hmac("5555555555554444"));
    }

    @Test
    void maskAndLast4() {
        assertThat(PanProtector.mask(PAN)).isEqualTo("411111******1111");
        assertThat(PanProtector.mask("9891234567890122")).isEqualTo("989123******0122");
        assertThat(PanProtector.last4(PAN)).isEqualTo("1111");
    }
}
