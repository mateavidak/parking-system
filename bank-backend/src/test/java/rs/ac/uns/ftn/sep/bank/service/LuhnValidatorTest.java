package rs.ac.uns.ftn.sep.bank.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class LuhnValidatorTest {

    @ParameterizedTest
    @ValueSource(strings = { "4111111111111111", "5555555555554444", "4012888888881881", "9891234567890122",
            "2223003122003222" })
    void validNumbersPass(String pan) {
        assertThat(LuhnValidator.isValid(pan)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = { "4111111111111112", "5555555555554445", "1234567812345678", "", "4111-1111-1111-1111",
            "41111111111111a1" })
    void invalidNumbersFail(String pan) {
        assertThat(LuhnValidator.isValid(pan)).isFalse();
    }

    @org.junit.jupiter.api.Test
    void nullFails() {
        assertThat(LuhnValidator.isValid(null)).isFalse();
    }
}
