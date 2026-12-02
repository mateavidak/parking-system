package rs.ac.uns.ftn.sep.bank.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;

import rs.ac.uns.ftn.sep.bank.config.CardBrandProperties;
import rs.ac.uns.ftn.sep.bank.config.CardBrandProperties.Brand;

class CardBrandResolverTest {

    private final CardBrandResolver resolver = new CardBrandResolver(new CardBrandProperties(List.of(
            new Brand("VISA", "Visa", List.of("4"), List.of(16)),
            new Brand("MASTERCARD", "Mastercard", List.of("51-55", "2221-2720"), List.of(16)),
            new Brand("DINA", "DinaCard", List.of("9891"), List.of(16)))));

    @Test
    void resolvesAllBrands() {
        assertThat(code("4111111111111111")).isEqualTo("VISA");
        assertThat(code("5555555555554444")).isEqualTo("MASTERCARD");
        assertThat(code("5105105105105100")).isEqualTo("MASTERCARD");
        assertThat(code("9891234567890122")).isEqualTo("DINA");
    }

    @Test
    void mastercardRange2221To2720() {
        assertThat(code("2221000000000009")).isEqualTo("MASTERCARD");
        assertThat(code("2720990000000000")).isEqualTo("MASTERCARD");
        assertThat(resolver.resolve("2220990000000000")).isEmpty();
        assertThat(resolver.resolve("2721000000000000")).isEmpty();
    }

    @Test
    void unsupportedBrandOrLength() {
        assertThat(resolver.resolve("378282246310005")).isEmpty(); // Amex
        assertThat(resolver.resolve("5600000000000000")).isEmpty();
        assertThat(resolver.resolve("411111111111")).isEmpty(); // wrong length
        assertThat(resolver.resolve("abc")).isEmpty();
        assertThat(resolver.resolve(null)).isEmpty();
    }

    @Test
    void invalidPrefixConfigIsRejected() {
        assertThatThrownBy(() -> new CardBrandResolver(new CardBrandProperties(List.of(
                new Brand("X", "X", List.of("51-5"), List.of(16)))))).isInstanceOf(IllegalStateException.class);
    }

    private String code(String pan) {
        return resolver.resolve(pan).orElseThrow().code();
    }
}
