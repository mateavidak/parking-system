package rs.ac.uns.ftn.sep.psp.payment;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import javax.net.ssl.SSLContext;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ssl.SslBundle;
import org.springframework.boot.ssl.pem.PemSslStoreBundle;
import org.springframework.boot.ssl.pem.PemSslStoreDetails;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import okhttp3.mockwebserver.SocketPolicy;
import rs.ac.uns.ftn.sep.psp.domain.Merchant;
import rs.ac.uns.ftn.sep.psp.domain.MerchantPaymentMethod;
import rs.ac.uns.ftn.sep.psp.domain.MerchantStatus;
import rs.ac.uns.ftn.sep.psp.domain.PspTransaction;
import rs.ac.uns.ftn.sep.psp.notification.OutboxEvent;
import rs.ac.uns.ftn.sep.psp.notification.OutboxEventRepository;
import rs.ac.uns.ftn.sep.psp.repository.MerchantPaymentMethodRepository;
import rs.ac.uns.ftn.sep.psp.repository.PaymentMethodRepository;
import rs.ac.uns.ftn.sep.psp.support.IntegrationTest;
import tools.jackson.databind.JsonNode;

/**
 * Payment flow tests. The bank and the merchant webhook endpoint are HTTPS MockWebServers with the
 * dev certificates (bank-backend, parking-backend), verified with the dev CA like in production.
 * The outbox dispatcher and the reconciler are not scheduled here: tests call them directly.
 */
public abstract class PaymentIntegrationTest extends IntegrationTest {

    protected static final MockWebServer BANK = new MockWebServer();
    protected static final MockWebServer SHOP = new MockWebServer();
    protected static final List<RecordedRequest> BANK_REQUESTS = new CopyOnWriteArrayList<>();
    protected static final List<RecordedRequest> WEBHOOKS = new CopyOnWriteArrayList<>();
    /** Bank status answers by STAN (JSON); missing STAN -> CREATED. */
    protected static final Map<String, String> BANK_STATUS = new ConcurrentHashMap<>();
    /** HTTP error of the bank status query by STAN (e.g. 404 unknown request, 503). */
    protected static final Map<String, Integer> BANK_STATUS_ERRORS = new ConcurrentHashMap<>();
    protected static volatile boolean bankDown;
    /** When set, the bank answers POST payment-requests with this response (e.g. 422 / 400 ProblemDetail). */
    protected static volatile BankError bankError;
    /** Remaining webhook responses with status 500 per eventId before the shop answers 200. */
    protected static final Map<String, AtomicInteger> SHOP_FAILURES = new ConcurrentHashMap<>();

    static {
        try {
            BANK.useHttps(sslContext("bank-backend").getSocketFactory(), false);
            BANK.setDispatcher(new Dispatcher() {
                @Override
                public MockResponse dispatch(RecordedRequest request) {
                    if (bankDown) {
                        return new MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START);
                    }
                    BANK_REQUESTS.add(request);
                    BankError error = bankError;
                    if ("POST".equals(request.getMethod()) && error != null) {
                        return json(error.status(), error.body());
                    }
                    if ("POST".equals(request.getMethod())) {
                        String paymentId = "pid-" + UUID.randomUUID();
                        String path = request.getBody().clone().readUtf8().contains("\"type\":\"QR\"") ? "/pay/qr/" : "/pay/";
                        return json(201, "{\"paymentId\":\"" + paymentId + "\",\"paymentUrl\":\"https://localhost:8445" + path
                                + paymentId + "\",\"expiresAt\":\""
                                + Instant.now().plus(15, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS) + "\"}");
                    }
                    String stan = request.getRequestUrl().queryParameter("stan");
                    if (BANK_STATUS_ERRORS.containsKey(stan)) {
                        return json(BANK_STATUS_ERRORS.get(stan), "{\"detail\":\"test\"}");
                    }
                    return json(200, BANK_STATUS.getOrDefault(stan,
                            "{\"status\":\"CREATED\",\"globalTransactionId\":null,\"acquirerTimestamp\":null,\"maskedPan\":null}"));
                }
            });
            BANK.start();
            SHOP.useHttps(sslContext("parking-backend").getSocketFactory(), false);
            SHOP.setDispatcher(new Dispatcher() {
                @Override
                public MockResponse dispatch(RecordedRequest request) {
                    WEBHOOKS.add(request);
                    AtomicInteger failures = SHOP_FAILURES.get(String.valueOf(request.getHeader("X-Event-Id")));
                    boolean fail = failures != null && failures.getAndUpdate(n -> Math.max(0, n - 1)) > 0;
                    return new MockResponse().setResponseCode(fail ? 500 : 200);
                }
            });
            SHOP.start();
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    @DynamicPropertySource
    static void paymentProperties(DynamicPropertyRegistry registry) {
        registry.add("app.services.bank-backend-url", () -> "https://localhost:" + BANK.getPort());
        registry.add("app.payment.outbox-poll-ms", () -> "3600000");
        registry.add("app.payment.reconcile-poll-ms", () -> "3600000");
    }

    @Autowired
    protected PaymentMethodRepository paymentMethodRepository;
    @Autowired
    protected MerchantPaymentMethodRepository merchantPaymentMethodRepository;
    @Autowired
    protected PaymentTransactionRepository transactionRepository;
    @Autowired
    protected OutboxEventRepository outboxRepository;
    @Autowired
    protected JdbcTemplate jdbcTemplate;

    protected static SSLContext sslContext(String component) {
        String dir = System.getenv().getOrDefault("CERTS_DIR", "../infra/certs/out");
        PemSslStoreDetails keyStore = PemSslStoreDetails.forCertificate("file:" + dir + "/" + component + ".crt")
                .withPrivateKey("file:" + dir + "/" + component + ".key");
        return SslBundle.of(new PemSslStoreBundle(keyStore, null)).createSslContext();
    }

    private static MockResponse json(int status, String body) {
        return new MockResponse().setResponseCode(status).setHeader("Content-Type", "application/json").setBody(body);
    }

    /** Merchant with all URLs (webhook -> SHOP mock) and the given method subscriptions. */
    protected PayingMerchant createPayingMerchant(Map<String, Boolean> methods) {
        TestMerchant base = createMerchant(MerchantStatus.ACTIVE);
        Merchant merchant = merchantRepository.findById(base.id()).orElseThrow();
        merchant.setSuccessUrl("https://localhost:4201/payment/success");
        merchant.setFailedUrl("https://localhost:4201/payment/failed");
        merchant.setErrorUrl("https://localhost:4201/payment/error");
        merchant.setWebhookUrl("https://localhost:" + SHOP.getPort() + "/api/v1/payments/notifications");
        merchantRepository.save(merchant);
        String bankMerchantId = "BANK-" + base.merchantCode();
        String bankKey = "bank-key-" + UUID.randomUUID();
        methods.forEach((code, active) -> {
            MerchantPaymentMethod subscription = new MerchantPaymentMethod(merchant.getId(),
                    paymentMethodRepository.findByCode(code).orElseThrow());
            subscription.setActive(active);
            subscription.setConfigEncrypted(secretCipher.encrypt(
                    "{\"bankMerchantId\":\"" + bankMerchantId + "\",\"bankHmacKey\":\"" + bankKey + "\"}"));
            merchantPaymentMethodRepository.save(subscription);
        });
        return new PayingMerchant(base, bankMerchantId, bankKey);
    }

    protected PayingMerchant createCardMerchant() {
        return createPayingMerchant(Map.of("CARD", true));
    }

    protected String initiateBody(String amount, String currency, UUID orderId) {
        return "{\"amount\":" + amount + ",\"currency\":\"" + currency + "\",\"merchantOrderId\":\"" + orderId
                + "\",\"merchantTimestamp\":\"" + Instant.now().truncatedTo(ChronoUnit.SECONDS) + "\"}";
    }

    protected JsonNode initiate(PayingMerchant merchant, String amount, UUID orderId) throws Exception {
        MvcResult result = mvc.perform(signed("POST", "/api/v1/payments", merchant.api(),
                initiateBody(amount, "RSD", orderId))).andReturn();
        if (result.getResponse().getStatus() != 201) {
            throw new IllegalStateException("Initiation failed: " + result.getResponse().getStatus() + " "
                    + result.getResponse().getContentAsString());
        }
        return json.readTree(result.getResponse().getContentAsString());
    }

    protected static String tokenOf(JsonNode initiated) {
        String url = initiated.get("paymentUrl").asString();
        return url.substring(url.lastIndexOf('/') + 1);
    }

    protected MockHttpServletRequestBuilder selectMethod(String token, String code) {
        return MockMvcRequestBuilders.post("/api/v1/checkout/" + token + "/method")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"methodCode\":\"" + code + "\"}");
    }

    /** Initiated payment with CARD chosen (PENDING). */
    protected PspTransaction pendingCardPayment(PayingMerchant merchant) throws Exception {
        JsonNode initiated = initiate(merchant, "240.00", UUID.randomUUID());
        mvc.perform(selectMethod(tokenOf(initiated), "CARD")).andReturn();
        return transactionRepository.findById(UUID.fromString(initiated.get("pspTransactionId").asString()))
                .orElseThrow();
    }

    /** Bank callback signed according to Z5 with the given key. */
    protected MockHttpServletRequestBuilder bankCallback(PayingMerchant merchant, PspTransaction transaction,
            String status, String key) {
        return bankCallback(merchant, transaction, status, key, transaction.getPaymentMethodCode());
    }

    protected MockHttpServletRequestBuilder bankCallback(PayingMerchant merchant, PspTransaction transaction,
            String status, String key, String methodCode) {
        String body = "{\"paymentId\":\"" + transaction.getProviderReference() + "\",\"stan\":\"" + transaction.getStan()
                + "\",\"pspTimestamp\":\"" + transaction.getPspTimestamp() + "\",\"status\":\"" + status
                + "\",\"globalTransactionId\":\"" + UUID.randomUUID() + "\",\"acquirerTimestamp\":\""
                + Instant.now().truncatedTo(ChronoUnit.SECONDS) + ("CARD".equals(transaction.getPaymentMethodCode())
                        ? "\",\"maskedPan\":\"411111******1111\"}" : "\"}");
        long ts = Instant.now().getEpochSecond();
        return MockMvcRequestBuilders.post("/api/v1/plugin-callbacks/" + methodCode)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .header("X-Bank-Merchant-Id", merchant.bankMerchantId())
                .header("X-Timestamp", Long.toString(ts))
                .header("X-Signature", hmacSigner.sign(key, ts + "." + body));
    }

    protected PspTransaction reload(PspTransaction transaction) {
        return transactionRepository.findById(transaction.getId()).orElseThrow();
    }

    protected List<OutboxEvent> outboxOf(PspTransaction transaction) {
        return outboxRepository.findAllByAggregateIdOrderByCreatedAt(transaction.getId());
    }

    protected static BigDecimal amount(String value) {
        return new BigDecimal(value);
    }

    public record PayingMerchant(TestMerchant api, String bankMerchantId, String bankKey) {
    }

    public record BankError(int status, String body) {
    }
}
