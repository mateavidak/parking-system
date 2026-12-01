package rs.ac.uns.ftn.sep.psp.security;

import java.util.UUID;

/**
 * Authenticated merchant of a {@code /api/v1/payments/**} request. Controllers receive it with
 * {@code @AuthenticationPrincipal MerchantPrincipal merchant}.
 */
public record MerchantPrincipal(UUID merchantId, String merchantCode) {
}
