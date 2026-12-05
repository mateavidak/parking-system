package rs.ac.uns.ftn.sep.bank.service;

import java.math.BigDecimal;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.core.annotation.Order;

import rs.ac.uns.ftn.sep.bank.config.DevDataProperties;
import rs.ac.uns.ftn.sep.bank.config.DevDataProperties.Customer;
import rs.ac.uns.ftn.sep.bank.domain.Account;
import rs.ac.uns.ftn.sep.bank.domain.AccountOwnerType;
import rs.ac.uns.ftn.sep.bank.domain.BankMerchant;
import rs.ac.uns.ftn.sep.bank.domain.BankMerchantStatus;
import rs.ac.uns.ftn.sep.bank.domain.Card;
import rs.ac.uns.ftn.sep.bank.repository.AccountRepository;
import rs.ac.uns.ftn.sep.bank.repository.BankMerchantRepository;
import rs.ac.uns.ftn.sep.bank.repository.CardRepository;
import rs.ac.uns.ftn.sep.bank.security.PanProtector;
import rs.ac.uns.ftn.sep.bank.security.SecretCipher;

/**
 * Development data (profile dev only, idempotent, Z6): merchant account and bank_merchant of the
 * parking system, customer accounts and their test cards. Seeded in Java because the PAN and the
 * merchant HMAC key must be stored encrypted.
 */
@Component
@Profile("dev")
@Order(0)
public class DevDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DevDataSeeder.class);
    private static final String SYSTEM = "system";

    private final DevDataProperties dev;
    private final AccountRepository accountRepository;
    private final BankMerchantRepository merchantRepository;
    private final CardRepository cardRepository;
    private final SecretCipher secretCipher;
    private final PanProtector panProtector;
    private final CardBrandResolver brandResolver;
    private final AuditService auditService;

    public DevDataSeeder(DevDataProperties dev, AccountRepository accountRepository,
            BankMerchantRepository merchantRepository, CardRepository cardRepository, SecretCipher secretCipher,
            PanProtector panProtector, CardBrandResolver brandResolver, AuditService auditService) {
        this.dev = dev;
        this.accountRepository = accountRepository;
        this.merchantRepository = merchantRepository;
        this.cardRepository = cardRepository;
        this.secretCipher = secretCipher;
        this.panProtector = panProtector;
        this.brandResolver = brandResolver;
        this.auditService = auditService;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (dev.merchant() == null) {
            log.warn("app.dev-data is not configured, dev data is not seeded");
            return;
        }
        DevDataProperties.Merchant m = dev.merchant();
        var existingMerchant = merchantRepository.findByMerchantId(m.bankMerchantId());
        if (existingMerchant.isEmpty()) {
            Account merchantAccount = accountRepository.findByAccountNumber(m.accountNumber())
                    .orElseGet(() -> createAccount(m.accountNumber(), m.ownerName(), AccountOwnerType.MERCHANT,
                            m.currency(), BigDecimal.ZERO));
            BankMerchant merchant = new BankMerchant();
            merchant.setMerchantId(m.bankMerchantId());
            merchant.setName(m.name());
            merchant.setAccountId(merchantAccount.getId());
            merchant.setHmacKeyEncrypted(secretCipher.encrypt(m.hmacKey()));
            merchant.setStatus(BankMerchantStatus.ACTIVE);
            merchant = merchantRepository.save(merchant);
            log.info("Dev bank merchant {} created", m.bankMerchantId());
            auditService.success(SYSTEM, AuditActions.DEV_DATA_SEED, AuditActions.ENTITY_BANK_MERCHANT,
                    merchant.getId(), "bankMerchantId=" + m.bankMerchantId());
        }
        // Correct the old demo account's IPS check digits while preserving its ID.
        existingMerchant.flatMap(merchant -> accountRepository.findById(merchant.getAccountId()))
                .filter(account -> "BANK-MERCHANT-PARKING".equals(m.bankMerchantId())
                        && "265000000000000007".equals(m.accountNumber())
                        && "265000000000000001".equals(account.getAccountNumber()))
                .ifPresent(account -> account.setAccountNumber(m.accountNumber()));
        for (Customer customer : dev.customers()) {
            seedCustomer(customer);
        }
    }

    private void seedCustomer(Customer c) {
        Account account = accountRepository.findByAccountNumber(c.accountNumber())
                .orElseGet(() -> createAccount(c.accountNumber(), c.ownerName(), AccountOwnerType.CUSTOMER,
                        c.currency(), c.balance()));
        String panHmac = panProtector.hmac(c.pan());
        if (cardRepository.findByPanHmac(panHmac).isPresent()) {
            return;
        }
        String brand = brandResolver.resolve(c.pan())
                .orElseThrow(() -> new IllegalStateException("Dev card of account " + c.accountNumber()
                        + " has an unsupported brand"))
                .code();
        Card card = new Card();
        card.setAccountId(account.getId());
        card.setPanEncrypted(panProtector.encrypt(c.pan()));
        card.setPanHmac(panHmac);
        card.setPanLast4(PanProtector.last4(c.pan()));
        card.setCardHolderName(c.ownerName());
        card.setExpiryMonth((short) c.expiryMonth());
        card.setExpiryYear((short) c.expiryYear());
        card.setBrand(brand);
        card = cardRepository.save(card);
        log.info("Dev card {} ****{} created for account {}", brand, card.getPanLast4(), c.accountNumber());
        auditService.success(SYSTEM, AuditActions.DEV_DATA_SEED, AuditActions.ENTITY_ACCOUNT, account.getId(),
                "card " + brand + " last4=" + card.getPanLast4());
    }

    private Account createAccount(String number, String owner, AccountOwnerType type, String currency,
            BigDecimal balance) {
        Account account = new Account();
        account.setAccountNumber(number);
        account.setOwnerName(owner);
        account.setOwnerType(type);
        account.setCurrency(currency);
        account.setBalance(balance);
        account.setReservedAmount(BigDecimal.ZERO);
        account = accountRepository.save(account);
        log.info("Dev account {} ({}) created", number, type);
        return account;
    }
}
