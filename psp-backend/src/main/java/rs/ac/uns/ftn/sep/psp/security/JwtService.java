package rs.ac.uns.ftn.sep.psp.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.UUID;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Service;

import rs.ac.uns.ftn.sep.psp.config.SecurityProperties;
import rs.ac.uns.ftn.sep.psp.domain.PspUser;
import rs.ac.uns.ftn.sep.psp.domain.UserRole;

/**
 * Issues dashboard JWTs (HS256, Z2). Claims: sub = user id, role, merchantId (merchant admins only),
 * scope and tv (token version). FULL tokens last {@code access-token-minutes}, step tokens
 * {@code step-token-minutes}. Validation is configured in {@code SecurityConfig}.
 */
@Service
public class JwtService {

    public static final String CLAIM_ROLE = "role";
    public static final String CLAIM_MERCHANT_ID = "merchantId";
    public static final String CLAIM_SCOPE = "scope";
    public static final String CLAIM_TOKEN_VERSION = "tv";
    public static final String ISSUER = "psp-backend";
    private static final int KEY_BYTES = 32;

    private final SecretKey key;
    private final JwtEncoder encoder;
    private final SecurityProperties properties;
    private final Clock clock;

    public JwtService(SecurityProperties properties, Clock clock) {
        this.key = secretKey(properties.jwtSecret());
        this.encoder = NimbusJwtEncoder.withSecretKey(key).algorithm(MacAlgorithm.HS256).build();
        this.properties = properties;
        this.clock = clock;
    }

    /** Decodes and validates PSP_JWT_SECRET (Base64, exactly 32 bytes); fails fast otherwise. */
    public static SecretKey secretKey(String base64Secret) {
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(base64Secret == null ? "" : base64Secret.trim());
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException("PSP_JWT_SECRET nije ispravan Base64 zapis");
        }
        if (bytes.length != KEY_BYTES) {
            throw new IllegalStateException("PSP_JWT_SECRET mora biti tačno " + KEY_BYTES + " bajta (Base64)");
        }
        SecretKeySpec spec = new SecretKeySpec(bytes, "HmacSHA256");
        Arrays.fill(bytes, (byte) 0);
        return spec;
    }

    public SecretKey key() {
        return key;
    }

    public IssuedToken issue(PspUser user, TokenScope scope) {
        Duration lifetime = Duration.ofMinutes(scope == TokenScope.FULL
                ? properties.accessTokenMinutes()
                : properties.stepTokenMinutes());
        Instant now = clock.instant();
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .subject(user.getId().toString())
                .id(UUID.randomUUID().toString())
                .issuedAt(now)
                .expiresAt(now.plus(lifetime))
                .claim(CLAIM_ROLE, user.getRole().name())
                .claim(CLAIM_SCOPE, scope.name())
                .claim(CLAIM_TOKEN_VERSION, user.getTokenVersion());
        if (user.getRole() == UserRole.MERCHANT_ADMIN && user.getMerchantId() != null) {
            claims.claim(CLAIM_MERCHANT_ID, user.getMerchantId().toString());
        }
        String token = encoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(), claims.build())).getTokenValue();
        return new IssuedToken(token, lifetime.toSeconds());
    }

    public record IssuedToken(String token, long expiresInSeconds) {
    }
}
