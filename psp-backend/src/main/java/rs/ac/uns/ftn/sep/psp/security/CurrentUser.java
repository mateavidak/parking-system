package rs.ac.uns.ftn.sep.psp.security;

import java.util.UUID;

import org.springframework.security.oauth2.jwt.Jwt;

import rs.ac.uns.ftn.sep.psp.api.ApiException;

/** Reads the identity of a dashboard user from the validated JWT (never from the URL). */
public final class CurrentUser {

    private CurrentUser() {
    }

    public static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }

    public static UUID merchantId(Jwt jwt) {
        String merchantId = jwt.getClaimAsString(JwtService.CLAIM_MERCHANT_ID);
        if (merchantId == null) {
            throw ApiException.forbidden("Nemate pravo pristupa");
        }
        return UUID.fromString(merchantId);
    }
}
