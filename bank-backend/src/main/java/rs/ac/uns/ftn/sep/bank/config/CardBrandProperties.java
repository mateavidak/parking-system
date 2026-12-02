package rs.ac.uns.ftn.sep.bank.config;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Accepted card brands ({@code app.card.brands}). */
@ConfigurationProperties("app.card")
public record CardBrandProperties(List<Brand> brands) {

    public CardBrandProperties {
        brands = brands == null ? List.of() : List.copyOf(brands);
    }

    /**
     * A card brand. Each prefix is a number ("4") or an inclusive range of equally long numbers
     * ("2221-2720"); lengths are the allowed PAN lengths.
     */
    public record Brand(String code, String name, List<String> prefixes, List<Integer> lengths) {
        public Brand {
            prefixes = prefixes == null ? List.of() : List.copyOf(prefixes);
            lengths = lengths == null ? List.of() : List.copyOf(lengths);
        }
    }
}
