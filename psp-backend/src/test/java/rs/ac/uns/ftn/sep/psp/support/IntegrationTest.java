package rs.ac.uns.ftn.sep.psp.support;

import java.time.Instant;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import rs.ac.uns.ftn.sep.psp.TestcontainersConfiguration;
import rs.ac.uns.ftn.sep.psp.domain.AuditOutcome;
import rs.ac.uns.ftn.sep.psp.domain.Merchant;
import rs.ac.uns.ftn.sep.psp.domain.MerchantStatus;
import rs.ac.uns.ftn.sep.psp.plugin.PaymentPluginRegistry;
import rs.ac.uns.ftn.sep.psp.repository.AuditLogRepository;
import rs.ac.uns.ftn.sep.psp.repository.MerchantRepository;
import rs.ac.uns.ftn.sep.psp.security.ApiKeyHasher;
import rs.ac.uns.ftn.sep.psp.security.HmacSigner;
import rs.ac.uns.ftn.sep.psp.security.SecretCipher;
import tools.jackson.databind.json.JsonMapper;

/**
 * Base class for integration tests: full context, MockMvc and PostgreSQL in Testcontainers. All
 * subclasses share one Spring context (and one database), so test data uses unique names.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
public abstract class IntegrationTest {

    @Autowired
    protected MockMvc mvc;
    @Autowired
    protected JsonMapper json;
    @Autowired
    protected MerchantRepository merchantRepository;
    @Autowired
    protected AuditLogRepository auditLogRepository;
    @Autowired
    protected ApiKeyHasher apiKeyHasher;
    @Autowired
    protected SecretCipher secretCipher;
    @Autowired
    protected HmacSigner hmacSigner;
    @MockitoSpyBean
    protected PaymentPluginRegistry pluginRegistry;

    protected static String unique(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
    }

    /** Merchant with known API credentials, created directly in the database. */
    protected TestMerchant createMerchant(MerchantStatus status) {
        String code = unique("T").toUpperCase();
        String apiKey = apiKeyHasher.generate();
        String secret = "test-shared-secret-" + UUID.randomUUID();
        Merchant merchant = new Merchant();
        merchant.setMerchantCode(code);
        merchant.setName(unique("Test merchant"));
        merchant.setStatus(status);
        merchant.setApiKeyHash(apiKeyHasher.hash(apiKey));
        merchant.setWebhookSecretEncrypted(secretCipher.encrypt(secret));
        merchant = merchantRepository.save(merchant);
        return new TestMerchant(merchant.getId(), code, apiKey, secret);
    }

    /** Request to the merchant API signed according to Z3. */
    protected MockHttpServletRequestBuilder signed(String method, String path, TestMerchant merchant, String body,
            long timestamp, String nonce) {
        String rawBody = body == null ? "" : body;
        String signature = hmacSigner.sign(merchant.sharedSecret(), timestamp + "." + nonce + "." + rawBody);
        MockHttpServletRequestBuilder request = MockMvcRequestBuilders.request(org.springframework.http.HttpMethod.valueOf(method), path)
                .header("X-Merchant-Id", merchant.merchantCode())
                .header("X-Api-Key", merchant.apiKey())
                .header("X-Timestamp", Long.toString(timestamp))
                .header("X-Nonce", nonce)
                .header("X-Signature", signature);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(rawBody);
        }
        return request;
    }

    protected MockHttpServletRequestBuilder signed(String method, String path, TestMerchant merchant, String body) {
        return signed(method, path, merchant, body, Instant.now().getEpochSecond(), UUID.randomUUID().toString());
    }

    protected long auditCount(String actor, String action, AuditOutcome outcome) {
        return auditLogRepository.findAll().stream()
                .filter(a -> actor == null || actor.equals(a.getActor()))
                .filter(a -> action.equals(a.getAction()) && a.getOutcome() == outcome)
                .count();
    }

    public record TestMerchant(UUID id, String merchantCode, String apiKey, String sharedSecret) {
    }
}
