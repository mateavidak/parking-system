package rs.ac.uns.ftn.sep.bank.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

import org.springframework.stereotype.Service;

import rs.ac.uns.ftn.sep.bank.domain.ExchangeRate;
import rs.ac.uns.ftn.sep.bank.repository.ExchangeRateRepository;

/**
 * Converts amounts with the bank's exchange rate list (table exchange_rate, rates to RSD):
 * result = amount x rate(from) / rate(to), rounded HALF_UP to 2 decimals.
 */
@Service
public class CurrencyConverter {

    private static final int AMOUNT_SCALE = 2;
    private static final int RATE_SCALE = 6;

    private final ExchangeRateRepository repository;

    public CurrencyConverter(ExchangeRateRepository repository) {
        this.repository = repository;
    }

    public boolean isSupported(String currency) {
        return currency != null && repository.existsByCurrency(currency);
    }

    public BigDecimal convert(BigDecimal amount, String from, String to) {
        return conversion(amount, from, to).amount();
    }

    /** Converted amount and the effective rate (rate(from) / rate(to), 6 decimals). */
    public Conversion conversion(BigDecimal amount, String from, String to) {
        BigDecimal fromRate = rateToRsd(from);
        BigDecimal toRate = rateToRsd(to);
        BigDecimal converted = amount.multiply(fromRate).divide(toRate, AMOUNT_SCALE, RoundingMode.HALF_UP);
        BigDecimal rate = fromRate.divide(toRate, RATE_SCALE, RoundingMode.HALF_UP);
        return new Conversion(converted, rate);
    }

    private BigDecimal rateToRsd(String currency) {
        return repository.findByCurrency(currency)
                .map(ExchangeRate::getRateToRsd)
                .orElseThrow(() -> new UnknownCurrencyException(currency));
    }

    public record Conversion(BigDecimal amount, BigDecimal rate) {
    }

    public static class UnknownCurrencyException extends RuntimeException {
        public UnknownCurrencyException(String currency) {
            super("No exchange rate for currency " + currency);
        }
    }
}
