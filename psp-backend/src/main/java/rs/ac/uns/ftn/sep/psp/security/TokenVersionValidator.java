package rs.ac.uns.ftn.sep.psp.security;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;

import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

import rs.ac.uns.ftn.sep.psp.domain.PspUser;
import rs.ac.uns.ftn.sep.psp.repository.PspUserRepository;

/**
 * After the signature check, verifies in the database that the user still exists, is not locked
 * and that the token version claim equals the user's current token_version (logout, password
 * change, suspension and admin reset increment it, which revokes every older token).
 */
public class TokenVersionValidator implements OAuth2TokenValidator<Jwt> {

    private static final OAuth2Error INVALID = new OAuth2Error(OAuth2ErrorCodes.INVALID_TOKEN,
            "Token nije važeći", null);

    private final PspUserRepository userRepository;
    private final Clock clock;

    public TokenVersionValidator(PspUserRepository userRepository, Clock clock) {
        this.userRepository = userRepository;
        this.clock = clock;
    }

    @Override
    public OAuth2TokenValidatorResult validate(Jwt jwt) {
        Optional<PspUser> user = parseUuid(jwt.getSubject()).flatMap(userRepository::findById);
        if (user.isEmpty()) {
            return OAuth2TokenValidatorResult.failure(INVALID);
        }
        PspUser u = user.get();
        Object tv = jwt.getClaims().get(JwtService.CLAIM_TOKEN_VERSION);
        boolean versionMatches = tv instanceof Number number && number.longValue() == u.getTokenVersion();
        boolean roleMatches = u.getRole().name().equals(jwt.getClaimAsString(JwtService.CLAIM_ROLE));
        if (!versionMatches || !roleMatches || u.isLocked(clock.instant())) {
            return OAuth2TokenValidatorResult.failure(INVALID);
        }
        return OAuth2TokenValidatorResult.success();
    }

    private static Optional<UUID> parseUuid(String value) {
        try {
            return Optional.of(UUID.fromString(value));
        } catch (RuntimeException ex) {
            return Optional.empty();
        }
    }
}
