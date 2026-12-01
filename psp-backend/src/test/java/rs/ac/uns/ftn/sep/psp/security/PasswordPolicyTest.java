package rs.ac.uns.ftn.sep.psp.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import rs.ac.uns.ftn.sep.psp.api.ApiException;
import rs.ac.uns.ftn.sep.psp.config.SecurityProperties;
import rs.ac.uns.ftn.sep.psp.domain.PasswordHistory;
import rs.ac.uns.ftn.sep.psp.domain.PspUser;
import rs.ac.uns.ftn.sep.psp.repository.PasswordHistoryRepository;

class PasswordPolicyTest {

    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(4);
    private final PasswordHistoryRepository history = mock(PasswordHistoryRepository.class);
    private PasswordPolicy policy;
    private PspUser user;

    @BeforeEach
    void setUp() {
        SecurityProperties props = new SecurityProperties("k", "p", "j", 15, 5, 5, 30, 15, 4, 12, 64, "SEP PSP", 1, null);
        policy = new PasswordPolicy(encoder, history, props);
        user = new PspUser();
        ReflectionTestUtils.setField(user, "id", UUID.randomUUID());
        user.setPasswordHash(encoder.encode("Current#Pass2026"));
        when(history.findAllByUserIdOrderByCreatedAtDesc(any())).thenReturn(List.of(
                new PasswordHistory(user.getId(), encoder.encode("Older#Pass2026a")),
                new PasswordHistory(user.getId(), encoder.encode("Older#Pass2026b")),
                new PasswordHistory(user.getId(), encoder.encode("Older#Pass2026c")),
                new PasswordHistory(user.getId(), encoder.encode("Oldest#Pass2026"))));
    }

    @Test
    void elevenCharactersAreRejected() {
        assertThat(policy.violations("Abcdefg#123", user)).contains("Lozinka mora imati najmanje 12 karaktera");
    }

    @Test
    void twelveCharactersAreAccepted() {
        assertThat(policy.violations("Abcdefg#1234", user)).isEmpty();
    }

    @Test
    void missingDigitIsRejected() {
        assertThat(policy.violations("Abcdefgh#ijk", user)).containsExactly("Lozinka mora sadržati bar jednu cifru");
    }

    @Test
    void missingSpecialCharacterIsRejected() {
        assertThat(policy.violations("Abcdefgh1234", user))
                .containsExactly("Lozinka mora sadržati bar jedan specijalni znak");
    }

    @Test
    void missingUpperAndLowerCaseAreRejected() {
        assertThat(policy.violations("abcdefgh#123", user)).containsExactly("Lozinka mora sadržati bar jedno veliko slovo");
        assertThat(policy.violations("ABCDEFGH#123", user)).containsExactly("Lozinka mora sadržati bar jedno malo slovo");
    }

    @Test
    void currentAndRecentPasswordsAreRejected() {
        assertThat(policy.violations("Current#Pass2026", user)).hasSize(1);
        assertThat(policy.violations("Older#Pass2026a", user)).hasSize(1);
        assertThat(policy.violations("Older#Pass2026c", user)).hasSize(1);
    }

    @Test
    void passwordOlderThanLastFourIsAccepted() {
        assertThat(policy.violations("Oldest#Pass2026", user)).isEmpty();
    }

    @Test
    void validateThrowsBadRequest() {
        assertThatThrownBy(() -> policy.validate("short", user))
                .isInstanceOf(ApiException.class)
                .hasMessage("Lozinka ne ispunjava pravila");
    }
}
