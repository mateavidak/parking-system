package rs.ac.uns.ftn.sep.psp.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import rs.ac.uns.ftn.sep.psp.domain.AuditOutcome;
import rs.ac.uns.ftn.sep.psp.domain.MerchantStatus;
import rs.ac.uns.ftn.sep.psp.service.AuditActions;
import rs.ac.uns.ftn.sep.psp.support.IntegrationTest;

class MerchantApiAuthenticationFilterTest extends IntegrationTest {

    private static final String PATH = "/api/v1/payments/test";
    private static final String BODY = "{\"amount\":100.00,\"currency\":\"RSD\"}";

    private TestMerchant merchant;

    @BeforeEach
    void setUp() {
        merchant = createMerchant(MerchantStatus.ACTIVE);
    }

    @Test
    void validSignedPostIsAcceptedAndBodyCanBeReadAgain() throws Exception {
        mvc.perform(signed("POST", PATH, merchant, BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.merchantCode").value(merchant.merchantCode()))
                .andExpect(jsonPath("$.echo.currency").value("RSD"));
        assertThat(auditCount(merchant.merchantCode(), AuditActions.MERCHANT_API_AUTH, AuditOutcome.SUCCESS))
                .isEqualTo(1);
    }

    @Test
    void validSignedGetIsAccepted() throws Exception {
        mvc.perform(signed("GET", PATH, merchant, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.merchantId").value(merchant.id().toString()));
    }

    @Test
    void wrongApiKeyIsRejected() throws Exception {
        TestMerchant wrongKey = new TestMerchant(merchant.id(), merchant.merchantCode(), "pk_wrong", merchant.sharedSecret());
        expectRejected(wrongKey, BODY, now(), UUID.randomUUID().toString());
    }

    @Test
    void wrongSignatureIsRejected() throws Exception {
        TestMerchant wrongSecret = new TestMerchant(merchant.id(), merchant.merchantCode(), merchant.apiKey(), "other");
        expectRejected(wrongSecret, BODY, now(), UUID.randomUUID().toString());
    }

    @Test
    void tamperedBodyIsRejected() throws Exception {
        long ts = now();
        String nonce = UUID.randomUUID().toString();
        String signature = hmacSigner.sign(merchant.sharedSecret(), ts + "." + nonce + "." + BODY);
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(PATH)
                        .header("X-Merchant-Id", merchant.merchantCode())
                        .header("X-Api-Key", merchant.apiKey())
                        .header("X-Timestamp", Long.toString(ts))
                        .header("X-Nonce", nonce)
                        .header("X-Signature", signature)
                        .contentType("application/json")
                        .content(BODY.replace("100.00", "1.00")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void oldTimestampIsRejected() throws Exception {
        expectRejected(merchant, BODY, now() - 301, UUID.randomUUID().toString());
    }

    @Test
    void replayedNonceIsRejected() throws Exception {
        long ts = now();
        String nonce = UUID.randomUUID().toString();
        mvc.perform(signed("POST", PATH, merchant, BODY, ts, nonce)).andExpect(status().isOk());
        expectRejected(merchant, BODY, ts, nonce);
    }

    @Test
    void suspendedMerchantIsRejected() throws Exception {
        TestMerchant suspended = createMerchant(MerchantStatus.SUSPENDED);
        expectRejected(suspended, BODY, now(), UUID.randomUUID().toString());
    }

    @Test
    void unknownMerchantAndMissingHeadersAreRejected() throws Exception {
        TestMerchant unknown = new TestMerchant(UUID.randomUUID(), "UNKNOWN-X", "pk_x", "s");
        mvc.perform(signed("POST", PATH, unknown, BODY)).andExpect(status().isUnauthorized());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(PATH))
                .andExpect(status().isUnauthorized());
    }

    private void expectRejected(TestMerchant m, String body, long ts, String nonce) throws Exception {
        long before = auditCount(m.merchantCode(), AuditActions.MERCHANT_API_AUTH, AuditOutcome.FAILURE);
        mvc.perform(signed("POST", PATH, m, body, ts, nonce))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.detail").value("Neuspešna autentifikacija zahteva"));
        assertThat(auditCount(m.merchantCode(), AuditActions.MERCHANT_API_AUTH, AuditOutcome.FAILURE))
                .isEqualTo(before + 1);
    }

    private static long now() {
        return Instant.now().getEpochSecond();
    }
}
