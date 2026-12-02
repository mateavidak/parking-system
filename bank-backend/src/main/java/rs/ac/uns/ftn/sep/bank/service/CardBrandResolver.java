package rs.ac.uns.ftn.sep.bank.service;

import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Component;

import rs.ac.uns.ftn.sep.bank.config.CardBrandProperties;
import rs.ac.uns.ftn.sep.bank.config.CardBrandProperties.Brand;

/**
 * Resolves the card brand from {@code app.card.brands}. A brand matches when the PAN length is
 * allowed and the PAN starts with one of its prefixes (a number or an inclusive range "from-to").
 * A PAN that matches no brand is unsupported.
 */
@Component
public class CardBrandResolver {

    private final List<Brand> brands;

    public CardBrandResolver(CardBrandProperties properties) {
        this.brands = properties.brands();
        if (brands.isEmpty()) {
            throw new IllegalStateException("app.card.brands must define at least one brand");
        }
        brands.forEach(brand -> brand.prefixes().forEach(CardBrandResolver::validatePrefix));
    }

    public List<Brand> brands() {
        return brands;
    }

    public Optional<Brand> resolve(String pan) {
        if (pan == null || !pan.chars().allMatch(Character::isDigit)) {
            return Optional.empty();
        }
        return brands.stream()
                .filter(brand -> brand.lengths().contains(pan.length()))
                .filter(brand -> brand.prefixes().stream().anyMatch(prefix -> matches(pan, prefix)))
                .findFirst();
    }

    public Optional<Brand> findByCode(String code) {
        return brands.stream().filter(brand -> brand.code().equals(code)).findFirst();
    }

    static boolean matches(String pan, String prefix) {
        int dash = prefix.indexOf('-');
        if (dash < 0) {
            return pan.startsWith(prefix);
        }
        String from = prefix.substring(0, dash).trim();
        String to = prefix.substring(dash + 1).trim();
        if (pan.length() < from.length()) {
            return false;
        }
        long value = Long.parseLong(pan.substring(0, from.length()));
        return value >= Long.parseLong(from) && value <= Long.parseLong(to);
    }

    private static void validatePrefix(String prefix) {
        String[] parts = prefix.split("-", -1);
        boolean valid = (parts.length == 1 || parts.length == 2)
                && java.util.Arrays.stream(parts).allMatch(p -> !p.isBlank() && p.trim().chars().allMatch(Character::isDigit))
                && (parts.length == 1 || parts[0].trim().length() == parts[1].trim().length());
        if (!valid) {
            throw new IllegalStateException("Invalid card brand prefix: " + prefix);
        }
    }
}
