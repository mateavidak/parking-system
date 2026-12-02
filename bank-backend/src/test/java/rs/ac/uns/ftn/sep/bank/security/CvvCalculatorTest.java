package rs.ac.uns.ftn.sep.bank.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import rs.ac.uns.ftn.sep.bank.config.CardFormProperties;
import rs.ac.uns.ftn.sep.bank.config.SecurityProperties;

class CvvCalculatorTest {

    private final CvvCalculator calculator = new CvvCalculator(
            new SecurityProperties(SecretCipherTest.DEV_KEY, "pan", "dev-bank-cvv-key-0123456789", 300, 1024),
            new CardFormProperties(3, 2, 150));

    @Test
    void stableAndAlwaysThreeDigits() {
        String cvv = calculator.cvv("4111111111111111", 12, 29);
        assertThat(cvv).matches("\\d{3}").isEqualTo(calculator.cvv("4111111111111111", 12, 29));
        for (int month = 1; month <= 12; month++) {
            assertThat(calculator.cvv("5555555555554444", month, 28)).matches("\\d{3}");
        }
    }

    @Test
    void differentExpiryGivesDifferentCode() {
        // At least one of several other dates must differ (a single collision is possible with 3 digits).
        String cvv = calculator.cvv("4111111111111111", 12, 29);
        boolean anyDifferent = false;
        for (int year = 26; year <= 35; year++) {
            anyDifferent |= !calculator.cvv("4111111111111111", 11, year).equals(cvv);
        }
        assertThat(anyDifferent).isTrue();
        assertThat(calculator.cvv("4111111111111111", 11, 29)).isNotEqualTo(cvv);
    }

    /** Values documented in README.md ("Test kartice") for the dev CVV key. */
    @Test
    void devTestCardCodesMatchReadme() {
        assertThat(calculator.cvv("4111111111111111", 12, 29)).isEqualTo("605");
        assertThat(calculator.cvv("5555555555554444", 11, 28)).isEqualTo("006");
        assertThat(calculator.cvv("9891234567890122", 6, 30)).isEqualTo("325");
        assertThat(calculator.cvv("4012888888881881", 1, 25)).isEqualTo("872");
    }

    @Test
    void matchesOnlyCorrectCode() {
        String cvv = calculator.cvv("4111111111111111", 12, 29);
        assertThat(calculator.matches("4111111111111111", 12, 29, cvv)).isTrue();
        String wrong = String.format("%03d", (Integer.parseInt(cvv) + 1) % 1000);
        assertThat(calculator.matches("4111111111111111", 12, 29, wrong)).isFalse();
        assertThat(calculator.matches("4111111111111111", 12, 29, null)).isFalse();
    }
}
