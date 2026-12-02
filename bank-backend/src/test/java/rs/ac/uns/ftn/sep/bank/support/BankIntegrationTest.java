package rs.ac.uns.ftn.sep.bank.support;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadLocalRandom;

import javax.net.ssl.SSLContext;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ssl.SslBundle;
import org.springframework.boot.ssl.pem.PemSslStoreBundle;
import org.springframework.boot.ssl.pem.PemSslStoreDetails;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import rs.ac.uns.ftn.sep.bank.TestcontainersConfiguration;
import rs.ac.uns.ftn.sep.bank.domain.Account;
import rs.ac.uns.ftn.sep.bank.domain.AccountOwnerType;
import rs.ac.uns.ftn.sep.bank.domain.Card;
import rs.ac.uns.ftn.sep.bank.repository.AccountRepository;
import rs.ac.uns.ftn.sep.bank.repository.AuditLogRepository;
import rs.ac.uns.ftn.sep.bank.repository.BankTransactionRepository;
import rs.ac.uns.ftn.sep.bank.repository.CardRepository;
import rs.ac.uns.ftn.sep.bank.repository.PaymentRequestRepository;
import rs.ac.uns.ftn.sep.bank.security.CvvCalculator;
import rs.ac.uns.ftn.sep.bank.security.HmacSigner;
import rs.ac.uns.ftn.sep.bank.security.PanProtector;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Integration tests: full context, MockMvc, PostgreSQL in Testcontainers and the PSP replaced by an
 * HTTPS MockWebServer with the dev psp-backend certificate (verified with the dev CA, as in production).
 * All subclasses share one context, one database and one PSP mock.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
public abstract class BankIntegrationTest {

    protected static final String MERCHANT_ID = "BANK-MERCHANT-PARKING";
    protected static final String HMAC_KEY = "dev-bank-hmac-key-parking-0123456789";
    protected static final String PETAR_PAN = "4111111111111111";
    protected static final String ANA_PAN = "5555555555554444";
    protected static final String JOVAN_PAN = "4012888888881881";

    protected static final MockWebServer PSP = new MockWebServer();
    protected static final List<RecordedRequest> CALLBACKS = new CopyOnWriteArrayList<>();
    protected static volatile int pspResponseCode = 200;

    static {
        try {
            PSP.useHttps(sslContext("psp-backend").getSocketFactory(), false);
            PSP.setDispatcher(new Dispatcher() {
                @Override
                public MockResponse dispatch(RecordedRequest request) {
                    CALLBACKS.add(request);
                    return new MockResponse().setResponseCode(pspResponseCode);
                }
            });
            PSP.start();
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    @DynamicPropertySource
    static void pspUrl(DynamicPropertyRegistry registry) {
        registry.add("app.psp.backend-url", () -> "https://localhost:" + PSP.getPort());
    }

    @Autowired
    protected MockMvc mvc;
    @Autowired
    protected JsonMapper json;
    @Autowired
    protected HmacSigner hmacSigner;
    @Autowired
    protected CvvCalculator cvvCalculator;
    @Autowired
    protected PanProtector panProtector;
    @Autowired
    protected AccountRepository accountRepository;
    @Autowired
    protected CardRepository cardRepository;
    @Autowired
    protected PaymentRequestRepository paymentRequestRepository;
    @Autowired
    protected BankTransactionRepository transactionRepository;
    @Autowired
    protected AuditLogRepository auditLogRepository;

    /** SSL context with a dev certificate from CERTS_DIR (default ../infra/certs/out). */
    protected static SSLContext sslContext(String component) {
        String dir = System.getenv().getOrDefault("CERTS_DIR", "../infra/certs/out");
        PemSslStoreDetails keyStore = PemSslStoreDetails.forCertificate("file:" + dir + "/" + component + ".crt")
                .withPrivateKey("file:" + dir + "/" + component + ".key");
        return SslBundle.of(new PemSslStoreBundle(keyStore, null)).createSslContext();
    }

    protected static String randomStan() {
        return String.format("%06d", ThreadLocalRandom.current().nextInt(1_000_000));
    }

    protected static String nowIso() {
        return Instant.now().truncatedTo(ChronoUnit.SECONDS).toString();
    }

    protected String requestBody(String amount, String currency, String stan, String pspTimestamp) {
        return "{\"bankMerchantId\":\"" + MERCHANT_ID + "\",\"type\":\"CARD\",\"amount\":" + amount
                + ",\"currency\":\"" + currency + "\",\"stan\":\"" + stan + "\",\"pspTimestamp\":\"" + pspTimestamp
                + "\"}";
    }

    /** POST signed according to Z5. */
    protected MockHttpServletRequestBuilder signedPost(String path, String body, String key, long timestamp) {
        return MockMvcRequestBuilders.post(path)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .header("X-Bank-Merchant-Id", MERCHANT_ID)
                .header("X-Timestamp", Long.toString(timestamp))
                .header("X-Signature", hmacSigner.sign(key, timestamp + "." + body));
    }

    /** GET signed according to Z5 (P = path with the raw query string). */
    protected MockHttpServletRequestBuilder signedGet(String pathWithQuery) {
        long ts = Instant.now().getEpochSecond();
        return MockMvcRequestBuilders.get(pathWithQuery)
                .header("X-Bank-Merchant-Id", MERCHANT_ID)
                .header("X-Timestamp", Long.toString(ts))
                .header("X-Signature", hmacSigner.sign(HMAC_KEY, ts + "." + pathWithQuery));
    }

    protected JsonNode createRequest(String amount, String currency) throws Exception {
        String body = requestBody(amount, currency, randomStan(), nowIso());
        MvcResult result = mvc.perform(signedPost("/api/v1/payment-requests", body, HMAC_KEY,
                Instant.now().getEpochSecond())).andReturn();
        if (result.getResponse().getStatus() != 201) {
            throw new IllegalStateException("Payment request not created: " + result.getResponse().getStatus());
        }
        return json.readTree(result.getResponse().getContentAsString());
    }

    protected String createPaymentId(String amount, String currency) throws Exception {
        return createRequest(amount, currency).get("paymentId").asString();
    }

    protected MockHttpServletRequestBuilder payForm(String paymentId, String pan, String name, String expiry,
            String cvv) {
        return MockMvcRequestBuilders.post("/pay/" + paymentId)
                .with(csrf())
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .param("pan", pan)
                .param("cardHolderName", name)
                .param("expiry", expiry)
                .param("securityCode", cvv);
    }

    protected String cvv(String pan, int month, int year) {
        return cvvCalculator.cvv(pan, month, year);
    }

    protected Account account(String number) {
        return accountRepository.findByAccountNumber(number).orElseThrow();
    }

    /** Waits for the PSP callback of the given payment (sent asynchronously after commit). */
    protected RecordedRequest awaitCallback(String paymentId, String status) throws InterruptedException {
        Instant deadline = Instant.now().plus(Duration.ofSeconds(10));
        while (Instant.now().isBefore(deadline)) {
            Optional<RecordedRequest> found = CALLBACKS.stream()
                    .filter(r -> {
                        String body = r.getBody().clone().readUtf8();
                        return body.contains(paymentId) && body.contains("\"status\":\"" + status + "\"");
                    })
                    .findFirst();
            if (found.isPresent()) {
                return found.get();
            }
            Thread.sleep(50);
        }
        throw new AssertionError("No " + status + " callback for payment " + paymentId);
    }

    /** New customer account with a new VISA card (unique, Luhn-valid PAN). */
    protected TestCard createCustomerCard(String holder, BigDecimal balance, int month, int year) {
        String pan = randomVisa();
        Account account = new Account();
        account.setAccountNumber("2659" + String.format("%014d", ThreadLocalRandom.current().nextLong(100_000_000_000_000L)));
        account.setOwnerName(holder);
        account.setOwnerType(AccountOwnerType.CUSTOMER);
        account.setCurrency("RSD");
        account.setBalance(balance);
        account.setReservedAmount(BigDecimal.ZERO);
        account = accountRepository.save(account);
        Card card = new Card();
        card.setAccountId(account.getId());
        card.setPanEncrypted(panProtector.encrypt(pan));
        card.setPanHmac(panProtector.hmac(pan));
        card.setPanLast4(PanProtector.last4(pan));
        card.setCardHolderName(holder);
        card.setExpiryMonth((short) month);
        card.setExpiryYear((short) year);
        card.setBrand("VISA");
        cardRepository.save(card);
        String expiry = String.format("%02d/%02d", month, year);
        return new TestCard(account.getId(), pan, holder, expiry, cvv(pan, month, year));
    }

    private static String randomVisa() {
        StringBuilder sb = new StringBuilder("4");
        for (int i = 0; i < 14; i++) {
            sb.append(ThreadLocalRandom.current().nextInt(10));
        }
        int sum = 0;
        for (int i = 0; i < sb.length(); i++) {
            int d = sb.charAt(sb.length() - 1 - i) - '0';
            if (i % 2 == 0) {
                d *= 2;
                if (d > 9) {
                    d -= 9;
                }
            }
            sum += d;
        }
        return sb.append((10 - sum % 10) % 10).toString();
    }

    public record TestCard(java.util.UUID accountId, String pan, String holder, String expiry, String cvv) {
    }
}
