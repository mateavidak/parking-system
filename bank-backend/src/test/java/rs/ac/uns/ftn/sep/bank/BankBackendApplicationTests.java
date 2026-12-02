package rs.ac.uns.ftn.sep.bank;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import rs.ac.uns.ftn.sep.bank.repository.AccountRepository;
import rs.ac.uns.ftn.sep.bank.repository.BankMerchantRepository;
import rs.ac.uns.ftn.sep.bank.repository.CardRepository;
import rs.ac.uns.ftn.sep.bank.repository.ExchangeRateRepository;
import rs.ac.uns.ftn.sep.bank.security.PanProtector;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
class BankBackendApplicationTests {

	@Autowired
	private CardRepository cardRepository;
	@Autowired
	private AccountRepository accountRepository;
	@Autowired
	private BankMerchantRepository merchantRepository;
	@Autowired
	private ExchangeRateRepository exchangeRateRepository;
	@Autowired
	private PanProtector panProtector;

	@Test
	void contextLoads() {
	}

	@Test
	void devDataIsSeededWithEncryptedCards() {
		assertThat(merchantRepository.findByMerchantId("BANK-MERCHANT-PARKING")).isPresent()
				.get().satisfies(m -> assertThat(m.getHmacKeyEncrypted()).startsWith("v1:"));
		assertThat(accountRepository.findByAccountNumber("265000000000000011")).isPresent();
		assertThat(cardRepository.findAll()).hasSizeGreaterThanOrEqualTo(4).allSatisfy(card -> {
			assertThat(card.getPanEncrypted()).startsWith("v1:");
			assertThat(card.getPanEncrypted()).doesNotContain(card.getPanLast4() + card.getPanLast4());
		});
		assertThat(cardRepository.findByPanHmac(panProtector.hmac("9891234567890122")))
				.get().extracting(c -> c.getBrand()).isEqualTo("DINA");
		assertThat(exchangeRateRepository.findByCurrency("EUR")).isPresent();
	}
}
