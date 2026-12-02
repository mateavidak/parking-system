package rs.ac.uns.ftn.sep.bank.config;

import java.math.BigDecimal;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Development data ({@code app.dev-data}, only in application-dev.yml). Public test cards only. */
@ConfigurationProperties("app.dev-data")
public record DevDataProperties(Merchant merchant, List<Customer> customers) {

    public DevDataProperties {
        customers = customers == null ? List.of() : List.copyOf(customers);
    }

    public record Merchant(String accountNumber, String ownerName, String currency, String bankMerchantId,
            String name, String hmacKey) {
        @Override
        public String toString() {
            return "Merchant[bankMerchantId=" + bankMerchantId + "]";
        }
    }

    public record Customer(String ownerName, String accountNumber, String currency, BigDecimal balance,
            String pan, int expiryMonth, int expiryYear) {
        @Override
        public String toString() {
            return "Customer[accountNumber=" + accountNumber + "]";
        }
    }
}
