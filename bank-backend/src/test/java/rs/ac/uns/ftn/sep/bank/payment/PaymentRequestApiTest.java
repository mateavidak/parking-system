package rs.ac.uns.ftn.sep.bank.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import rs.ac.uns.ftn.sep.bank.domain.AuditOutcome;
import rs.ac.uns.ftn.sep.bank.service.AuditActions;
import rs.ac.uns.ftn.sep.bank.support.BankIntegrationTest;
import tools.jackson.databind.JsonNode;

class PaymentRequestApiTest extends BankIntegrationTest {

    private static final String PATH = "/api/v1/payment-requests";

    @Test
    void createsPaymentRequest() throws Exception {
        String stan = randomStan();
        mvc.perform(signedPost(PATH, requestBody("240.00", "RSD", stan, nowIso()), HMAC_KEY, now()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.paymentId").isString())
                .andExpect(jsonPath("$.paymentUrl").value(org.hamcrest.Matchers.matchesPattern(
                        "https://localhost:8445/pay/[A-Za-z0-9_-]{43}")))
                .andExpect(jsonPath("$.expiresAt").isString());
    }

    @Test
    void wrongSignatureIsRejected() throws Exception {
        long before = failures();
        mvc.perform(signedPost(PATH, requestBody("240.00", "RSD", randomStan(), nowIso()), "wrong-key", now()))
                .andExpect(status().isUnauthorized());
        assertThat(failures()).isGreaterThan(before);
    }

    @Test
    void oldTimestampIsRejected() throws Exception {
        mvc.perform(signedPost(PATH, requestBody("240.00", "RSD", randomStan(), nowIso()), HMAC_KEY, now() - 301))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void oldPspTimestampIsRejected() throws Exception {
        String old = Instant.now().minusSeconds(400).truncatedTo(java.time.temporal.ChronoUnit.SECONDS).toString();
        mvc.perform(signedPost(PATH, requestBody("240.00", "RSD", randomStan(), old), HMAC_KEY, now()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void unknownBankMerchantIsRejected() throws Exception {
        String body = requestBody("240.00", "RSD", randomStan(), nowIso()).replace(MERCHANT_ID, "NEPOZNAT");
        long ts = now();
        mvc.perform(MockMvcRequestBuilders.post(PATH).contentType("application/json").content(body)
                        .header("X-Bank-Merchant-Id", "NEPOZNAT")
                        .header("X-Timestamp", Long.toString(ts))
                        .header("X-Signature", hmacSigner.sign(HMAC_KEY, ts + "." + body)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void invalidDataIsRejected() throws Exception {
        mvc.perform(signedPost(PATH, requestBody("240.001", "RSD", randomStan(), nowIso()), HMAC_KEY, now()))
                .andExpect(status().isBadRequest());
        mvc.perform(signedPost(PATH, requestBody("0", "RSD", randomStan(), nowIso()), HMAC_KEY, now()))
                .andExpect(status().isBadRequest());
        mvc.perform(signedPost(PATH, requestBody("10.00", "GBP", randomStan(), nowIso()), HMAC_KEY, now()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_CURRENCY"));
        mvc.perform(signedPost(PATH, requestBody("10.00", "RSD", "12345", nowIso()), HMAC_KEY, now()))
                .andExpect(status().isBadRequest());
        String unknownType = requestBody("10.00", "RSD", randomStan(), nowIso())
                .replace("\"CARD\"", "\"UNKNOWN\"");
        mvc.perform(signedPost(PATH, unknownType, HMAC_KEY, now())).andExpect(status().isBadRequest());
    }

    @Test
    void repeatedStanReturnsSamePaymentId() throws Exception {
        String body = requestBody("240.00", "RSD", randomStan(), nowIso());
        MvcResult first = mvc.perform(signedPost(PATH, body, HMAC_KEY, now())).andExpect(status().isCreated())
                .andReturn();
        MvcResult second = mvc.perform(signedPost(PATH, body, HMAC_KEY, now())).andExpect(status().isOk())
                .andReturn();
        assertThat(paymentId(second)).isEqualTo(paymentId(first));
    }

    @Test
    void statusQueryReturnsCreatedThenReserved() throws Exception {
        String stan = randomStan();
        String ts = nowIso();
        MvcResult created = mvc.perform(signedPost(PATH, requestBody("100.00", "RSD", stan, ts), HMAC_KEY, now()))
                .andExpect(status().isCreated()).andReturn();
        String query = PATH + "/status?bankMerchantId=" + MERCHANT_ID + "&stan=" + stan + "&pspTimestamp="
                + ts;
        mvc.perform(signedGet(query)).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CREATED"));

        mvc.perform(payForm(paymentId(created), PETAR_PAN, "Petar Petrović", "12/29", cvv(PETAR_PAN, 12, 29)))
                .andExpect(status().isSeeOther());
        mvc.perform(signedGet(query)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESERVED"))
                .andExpect(jsonPath("$.maskedPan").value("411111******1111"))
                .andExpect(jsonPath("$.globalTransactionId").isString())
                .andExpect(jsonPath("$.acquirerTimestamp").isString());
    }

    @Test
    void statusQueryWithWrongSignatureIsRejected() throws Exception {
        long ts = now();
        mvc.perform(MockMvcRequestBuilders.get(PATH + "/status?bankMerchantId=" + MERCHANT_ID + "&stan=000001&pspTimestamp=x")
                        .header("X-Bank-Merchant-Id", MERCHANT_ID)
                        .header("X-Timestamp", Long.toString(ts))
                        .header("X-Signature", hmacSigner.sign(HMAC_KEY, ts + "." + PATH + "/status")))
                .andExpect(status().isUnauthorized());
    }

    private String paymentId(MvcResult result) throws Exception {
        JsonNode node = json.readTree(result.getResponse().getContentAsString());
        return node.get("paymentId").asString();
    }

    private long failures() {
        return auditLogRepository.findAll().stream()
                .filter(a -> AuditActions.PSP_API_AUTH.equals(a.getAction()) && a.getOutcome() == AuditOutcome.FAILURE)
                .count();
    }

    private static long now() {
        return Instant.now().getEpochSecond();
    }
}
