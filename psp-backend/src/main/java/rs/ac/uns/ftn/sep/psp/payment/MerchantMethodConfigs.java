package rs.ac.uns.ftn.sep.psp.payment;

import java.util.UUID;

import org.springframework.stereotype.Component;

import rs.ac.uns.ftn.sep.psp.domain.MerchantPaymentMethod;
import rs.ac.uns.ftn.sep.psp.repository.MerchantPaymentMethodRepository;
import rs.ac.uns.ftn.sep.psp.security.SecretCipher;

/** Decrypted payment method config of a merchant (kept only in memory, never logged). */
@Component
public class MerchantMethodConfigs {

    private final MerchantPaymentMethodRepository repository;
    private final SecretCipher secretCipher;

    public MerchantMethodConfigs(MerchantPaymentMethodRepository repository, SecretCipher secretCipher) {
        this.repository = repository;
        this.secretCipher = secretCipher;
    }

    /** Config JSON or null when the merchant has no (configured) subscription for the method. */
    public String decrypt(UUID merchantId, String methodCode) {
        return repository.findByMerchantIdAndPaymentMethodCode(merchantId, methodCode)
                .map(MerchantPaymentMethod::getConfigEncrypted)
                .map(secretCipher::decrypt)
                .orElse(null);
    }
}
