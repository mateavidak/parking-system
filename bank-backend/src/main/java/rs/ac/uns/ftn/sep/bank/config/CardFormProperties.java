package rs.ac.uns.ftn.sep.bank.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Validation rules of the card form ({@code app.card-form}). */
@ConfigurationProperties("app.card-form")
public record CardFormProperties(int securityCodeLength, int holderNameMinLength, int holderNameMaxLength) {
}
