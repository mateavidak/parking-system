package rs.ac.uns.ftn.sep.psp.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import rs.ac.uns.ftn.sep.psp.config.DevDataProperties;
import rs.ac.uns.ftn.sep.psp.domain.Merchant;
import rs.ac.uns.ftn.sep.psp.domain.MerchantPaymentMethod;
import rs.ac.uns.ftn.sep.psp.domain.MerchantStatus;
import rs.ac.uns.ftn.sep.psp.domain.PaymentMethod;
import rs.ac.uns.ftn.sep.psp.domain.PspUser;
import rs.ac.uns.ftn.sep.psp.domain.UserRole;
import rs.ac.uns.ftn.sep.psp.repository.MerchantPaymentMethodRepository;
import rs.ac.uns.ftn.sep.psp.repository.MerchantRepository;
import rs.ac.uns.ftn.sep.psp.repository.PaymentMethodRepository;
import rs.ac.uns.ftn.sep.psp.repository.PspUserRepository;
import rs.ac.uns.ftn.sep.psp.security.ApiKeyHasher;
import rs.ac.uns.ftn.sep.psp.security.SecretCipher;

/**
 * Development data (profile dev only, idempotent, Z6): merchant PARKING with its MERCHANT_ADMIN and an
 * active bank payment subscriptions with encrypted configuration.
 */
@Component
@Profile("dev")
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class DevDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DevDataSeeder.class);
    private static final String SYSTEM = "system";

    private final DevDataProperties dev;
    private final MerchantRepository merchantRepository;
    private final PspUserRepository userRepository;
    private final PaymentMethodRepository paymentMethodRepository;
    private final MerchantPaymentMethodRepository merchantPaymentMethodRepository;
    private final ApiKeyHasher apiKeyHasher;
    private final SecretCipher secretCipher;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;

    public DevDataSeeder(DevDataProperties dev, MerchantRepository merchantRepository,
            PspUserRepository userRepository, PaymentMethodRepository paymentMethodRepository,
            MerchantPaymentMethodRepository merchantPaymentMethodRepository, ApiKeyHasher apiKeyHasher,
            SecretCipher secretCipher, PasswordEncoder passwordEncoder, AuditService auditService) {
        this.dev = dev;
        this.merchantRepository = merchantRepository;
        this.userRepository = userRepository;
        this.paymentMethodRepository = paymentMethodRepository;
        this.merchantPaymentMethodRepository = merchantPaymentMethodRepository;
        this.apiKeyHasher = apiKeyHasher;
        this.secretCipher = secretCipher;
        this.passwordEncoder = passwordEncoder;
        this.auditService = auditService;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        Merchant merchant = merchantRepository.findByMerchantCode(dev.merchantCode())
                .orElseGet(this::createMerchant);

        if (!userRepository.existsByUsername(dev.adminUsername())) {
            PspUser admin = new PspUser();
            admin.setUsername(dev.adminUsername());
            admin.setEmail(dev.adminEmail());
            admin.setPasswordHash(passwordEncoder.encode(dev.adminPassword()));
            admin.setRole(UserRole.MERCHANT_ADMIN);
            admin.setMerchantId(merchant.getId());
            admin.setMustChangePassword(true);
            userRepository.save(admin);
            log.info("Dev merchant admin '{}' created", dev.adminUsername());
        }

        subscribe(merchant, dev.paymentMethodCode());
        if ("CARD".equals(dev.paymentMethodCode())) {
            subscribe(merchant, "QR");
        }
    }

    private void subscribe(Merchant merchant, String methodCode) {
        if (merchantPaymentMethodRepository
                .findByMerchantIdAndPaymentMethodCode(merchant.getId(), methodCode).isEmpty()) {
            PaymentMethod method = paymentMethodRepository.findByCode(methodCode)
                    .orElseThrow(() -> new IllegalStateException(
                            "Payment method " + methodCode + " is not registered"));
            MerchantPaymentMethod subscription = new MerchantPaymentMethod(merchant.getId(), method);
            subscription.setActive(true);
            subscription.setConfigEncrypted(secretCipher.encrypt(dev.paymentMethodConfig()));
            merchantPaymentMethodRepository.save(subscription);
            log.info("Dev merchant {} subscribed to {}", dev.merchantCode(), methodCode);
        }
    }

    private Merchant createMerchant() {
        Merchant merchant = new Merchant();
        merchant.setMerchantCode(dev.merchantCode());
        merchant.setName(dev.merchantName());
        merchant.setStatus(MerchantStatus.ACTIVE);
        merchant.setApiKeyHash(apiKeyHasher.hash(dev.apiKey()));
        merchant.setWebhookSecretEncrypted(secretCipher.encrypt(dev.sharedSecret()));
        merchant.setSuccessUrl(dev.successUrl());
        merchant.setFailedUrl(dev.failedUrl());
        merchant.setErrorUrl(dev.errorUrl());
        merchant.setWebhookUrl(dev.webhookUrl());
        merchant = merchantRepository.save(merchant);
        log.info("Dev merchant {} created", dev.merchantCode());
        auditService.success(SYSTEM, AuditActions.DEV_DATA_SEED, AuditActions.ENTITY_MERCHANT, merchant.getId(),
                "merchantCode=" + dev.merchantCode());
        return merchant;
    }
}
