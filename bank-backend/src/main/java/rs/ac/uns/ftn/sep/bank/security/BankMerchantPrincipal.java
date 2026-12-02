package rs.ac.uns.ftn.sep.bank.security;

import java.util.UUID;

/** Bank merchant authenticated by the HMAC signature of a PSP request (Z5). */
public record BankMerchantPrincipal(UUID id, String merchantId) {
}
