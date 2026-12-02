package rs.ac.uns.ftn.sep.bank.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import rs.ac.uns.ftn.sep.bank.domain.ExchangeRate;
import rs.ac.uns.ftn.sep.bank.repository.ExchangeRateRepository;

class CurrencyConverterTest {

    private CurrencyConverter converter;

    @BeforeEach
    void setUp() {
        Map<String, String> rates = Map.of("RSD", "1.000000", "EUR", "117.200000", "USD", "100.500000");
        ExchangeRateRepository repository = mock(ExchangeRateRepository.class);
        when(repository.findByCurrency(anyString())).thenAnswer(inv -> {
            String rate = rates.get(inv.<String>getArgument(0));
            if (rate == null) {
                return Optional.empty();
            }
            ExchangeRate er = new ExchangeRate();
            er.setCurrency(inv.getArgument(0));
            er.setRateToRsd(new BigDecimal(rate));
            return Optional.of(er);
        });
        converter = new CurrencyConverter(repository);
    }

    @Test
    void eurToRsd() {
        assertThat(converter.convert(new BigDecimal("10.00"), "EUR", "RSD")).isEqualByComparingTo("1172.00");
        assertThat(converter.conversion(new BigDecimal("10.00"), "EUR", "RSD").rate()).isEqualByComparingTo("117.2");
    }

    @Test
    void sameCurrencyIsUnchanged() {
        assertThat(converter.convert(new BigDecimal("240.00"), "RSD", "RSD")).isEqualByComparingTo("240.00");
    }

    @Test
    void crossRateRoundsHalfUp() {
        // 1.00 USD = 100.5 / 117.2 EUR = 0.857508... -> 0.86
        assertThat(converter.convert(new BigDecimal("1.00"), "USD", "EUR")).isEqualByComparingTo("0.86");
        // 0.01 EUR = 1.172 RSD -> 1.17
        assertThat(converter.convert(new BigDecimal("0.01"), "EUR", "RSD")).isEqualByComparingTo("1.17");
    }

    @Test
    void unknownCurrencyFails() {
        assertThatThrownBy(() -> converter.convert(BigDecimal.ONE, "GBP", "RSD"))
                .isInstanceOf(CurrencyConverter.UnknownCurrencyException.class);
    }
}
