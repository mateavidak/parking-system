package rs.ac.uns.ftn.sep.bank.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import rs.ac.uns.ftn.sep.bank.repository.QrPaymentRepository;
import rs.ac.uns.ftn.sep.bank.support.BankIntegrationTest;

class QrPaymentTest extends BankIntegrationTest {
    private static final String PATH = "/api/v1/payment-requests";
    private static final String PAY = "/mobile/v1/qr/pay";
    private static final String PASSWORD = "ParkingDemo2026!";

    @Autowired
    private QrPaymentRepository qrPayments;

    @Test
    void cancellationFinalizesQrWithoutReservingFunds() throws Exception {
        String stan = randomStan();
        String timestamp = nowIso();
        String body = requestBody("60.00", "RSD", stan, timestamp).replace("\"CARD\"", "\"QR\"");
        var response = mvc.perform(signedPost(PATH, body, HMAC_KEY, Instant.parse(timestamp).getEpochSecond()))
                .andExpect(status().isCreated()).andReturn();
        String id = json.readTree(response.getResponse().getContentAsString()).path("paymentId").asText();
        var request = paymentRequestRepository.findByPaymentId(id).orElseThrow();
        var qr = qrPayments.findByPaymentRequestId(request.getId()).orElseThrow();
        String scan = json.writeValueAsString(Map.of("payload", qr.getPayload()));

        mvc.perform(post("/mobile/v1/qr/cancel").with(httpBasic("petar", PASSWORD))
                .contentType("application/json").content(scan))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DECLINED"));
        mvc.perform(post(PAY).with(httpBasic("petar", PASSWORD)).contentType("application/json").content(scan))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DECLINED"));
        var transaction = transactionRepository.findByPaymentRequestId(request.getId()).orElseThrow();
        assertThat(transaction.getDeclineReason()).isEqualTo("CUSTOMER_CANCELLED");
        assertThat(transaction.getDebitAmount()).isNull();
    }

    @Test
    void qrUsesFixedRsdAmountAndCanOnlyReserveFundsOnce() throws Exception {
        String stan = randomStan();
        String timestamp = nowIso();
        String body = requestBody("1.00", "EUR", stan, timestamp).replace("\"CARD\"", "\"QR\"");
        var response = mvc.perform(signedPost(PATH, body, HMAC_KEY, Instant.parse(timestamp).getEpochSecond()))
                .andExpect(status().isCreated()).andReturn();
        String id = json.readTree(response.getResponse().getContentAsString()).path("paymentId").asText();
        mvc.perform(get("/pay/qr/" + id)).andExpect(status().isOk());
        var request = paymentRequestRepository.findByPaymentId(id).orElseThrow();
        var qr = qrPayments.findByPaymentRequestId(request.getId()).orElseThrow();
        assertThat(qr.getAmountRsd()).isEqualByComparingTo("117.20");
        String payload = qr.getPayload();
        String scan = json.writeValueAsString(Map.of("payload", payload));

        mvc.perform(post(PAY).contentType("application/json").content(scan)).andExpect(status().isUnauthorized());
        mvc.perform(post(PAY).with(httpBasic("petar", PASSWORD)).contentType("application/json")
                .content(scan.replace("117,20", "117,21"))).andExpect(status().isNotFound());
        var first = mvc.perform(post(PAY).with(httpBasic("petar", PASSWORD))
                .contentType("application/json").content(scan))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("RESERVED")).andReturn();
        var replay = mvc.perform(post(PAY).with(httpBasic("petar", PASSWORD))
                .contentType("application/json").content(scan)).andExpect(status().isOk()).andReturn();
        assertThat(replay.getResponse().getContentAsString()).isEqualTo(first.getResponse().getContentAsString());
        mvc.perform(post(PAY).with(httpBasic("ana", PASSWORD))
                .contentType("application/json").content(scan)).andExpect(status().isGone());
        mvc.perform(signedGet(PATH + "/status?bankMerchantId=" + MERCHANT_ID + "&stan=" + stan
                + "&pspTimestamp=" + timestamp)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESERVED"));
    }
}
