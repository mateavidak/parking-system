package rs.ac.uns.ftn.sep.psp.security;

import java.util.ArrayList;
import java.util.List;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import rs.ac.uns.ftn.sep.psp.api.ApiException;
import rs.ac.uns.ftn.sep.psp.config.SecurityProperties;
import rs.ac.uns.ftn.sep.psp.domain.PasswordHistory;
import rs.ac.uns.ftn.sep.psp.domain.PspUser;
import rs.ac.uns.ftn.sep.psp.repository.PasswordHistoryRepository;

/**
 * Password policy (Z2, PCI DSS 8): minimum length, upper and lower case letter, digit and special
 * character; must differ from the last {@code password-history-size} passwords. Limits come from
 * {@code app.security}.
 */
@Component
public class PasswordPolicy {

    private final PasswordEncoder passwordEncoder;
    private final PasswordHistoryRepository historyRepository;
    private final int historySize;
    private final int minLength;
    private final int maxLength;

    public PasswordPolicy(PasswordEncoder passwordEncoder, PasswordHistoryRepository historyRepository,
            SecurityProperties properties) {
        this.passwordEncoder = passwordEncoder;
        this.historyRepository = historyRepository;
        this.historySize = properties.passwordHistorySize();
        this.minLength = properties.passwordMinLength();
        this.maxLength = properties.passwordMaxLength();
    }

    /** Throws 400 with the list of violated rules. */
    public void validate(String newPassword, PspUser user) {
        List<String> violations = violations(newPassword, user);
        if (!violations.isEmpty()) {
            throw ApiException.badRequest("Lozinka ne ispunjava pravila", violations);
        }
    }

    public List<String> violations(String newPassword, PspUser user) {
        List<String> violations = new ArrayList<>(complexityViolations(newPassword));
        if (newPassword != null && violations.isEmpty() && user != null && isRecentlyUsed(newPassword, user)) {
            violations.add("Nova lozinka ne sme biti ista kao neka od poslednjih " + historySize + " lozinki");
        }
        return violations;
    }

    private List<String> complexityViolations(String password) {
        List<String> violations = new ArrayList<>();
        if (password == null || password.length() < minLength) {
            violations.add("Lozinka mora imati najmanje " + minLength + " karaktera");
        }
        if (password == null) {
            return violations;
        }
        if (password.length() > maxLength) {
            violations.add("Lozinka može imati najviše " + maxLength + " karaktera");
        }
        if (password.chars().noneMatch(Character::isUpperCase)) {
            violations.add("Lozinka mora sadržati bar jedno veliko slovo");
        }
        if (password.chars().noneMatch(Character::isLowerCase)) {
            violations.add("Lozinka mora sadržati bar jedno malo slovo");
        }
        if (password.chars().noneMatch(Character::isDigit)) {
            violations.add("Lozinka mora sadržati bar jednu cifru");
        }
        if (password.chars().allMatch(Character::isLetterOrDigit)) {
            violations.add("Lozinka mora sadržati bar jedan specijalni znak");
        }
        if (password.chars().anyMatch(Character::isWhitespace)) {
            violations.add("Lozinka ne sme sadržati razmake");
        }
        return violations;
    }

    /** The current password plus the newest (history size - 1) previous ones. */
    private boolean isRecentlyUsed(String newPassword, PspUser user) {
        if (user.getPasswordHash() != null && passwordEncoder.matches(newPassword, user.getPasswordHash())) {
            return true;
        }
        if (user.getId() == null) {
            return false;
        }
        return historyRepository.findAllByUserIdOrderByCreatedAtDesc(user.getId()).stream()
                .limit(Math.max(0, historySize - 1L))
                .map(PasswordHistory::getPasswordHash)
                .anyMatch(hash -> passwordEncoder.matches(newPassword, hash));
    }
}
