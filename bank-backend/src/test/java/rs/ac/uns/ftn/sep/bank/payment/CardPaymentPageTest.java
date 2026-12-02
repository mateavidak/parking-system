package rs.ac.uns.ftn.sep.bank.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import okhttp3.mockwebserver.RecordedRequest;
import rs.ac.uns.ftn.sep.bank.domain.Account;
import rs.ac.uns.ftn.sep.bank.domain.BankTransaction;
import rs.ac.uns.ftn.sep.bank.domain.BankTransactionStatus;
import rs.ac.uns.ftn.sep.bank.domain.PaymentRequest;
import rs.ac.uns.ftn.sep.bank.domain.PaymentRequestStatus;
import rs.ac.uns.ftn.sep.bank.support.BankIntegrationTest;

class CardPaymentPageTest extends BankIntegrationTest {

    @Autowired
    private CardPaymentService cardPaymentService;
    @Autowired
    private PaymentRequestExpiryJob expiryJob;

    @Test
    void pageShowsAmountAsTextAndBrandLogos() throws Exception {
        String paymentId = createPaymentId("240.00", "RSD");
        mvc.perform(MockMvcRequestBuilders.get("/pay/" + paymentId))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("240.00")))
                .andExpect(content().string(containsString("Parking sistem d.o.o.")))
                .andExpect(content().string(containsString("/img/brands/VISA.svg")))
                .andExpect(content().string(containsString("/img/brands/MASTERCARD.svg")))
                .andExpect(content().string(containsString("/img/brands/DINA.svg")))
                .andExpect(content().string(containsString("name=\"_csrf\"")))
                .andExpect(content().string(not(containsString("name=\"amount\""))))
                .andExpect(content().string(containsString("<link rel=\"icon\" href=\"/favicon.svg\"")))
                .andExpect(header().string("Content-Security-Policy", "default-src 'self'; img-src 'self' data:; "
                        + "style-src 'self'; script-src 'self'; frame-ancestors 'none'; form-action 'self'"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("Referrer-Policy", "no-referrer"))
                .andExpect(header().string("Cache-Control", containsString("no-store")));
    }

    @Test
    void unknownPaymentShowsMessage() throws Exception {
        mvc.perform(MockMvcRequestBuilders.get("/pay/nepostojeci-zahtev-123456"))
                .andExpect(status().isNotFound())
                .andExpect(content().string(containsString("Nepoznat zahtev za plaćanje")));
    }

    @Test
    void successfulPaymentReservesFundsAndNotifiesPsp() throws Exception {
        BigDecimal reservedBefore = account("265000000000000011").getReservedAmount();
        String paymentId = createPaymentId("240.00", "RSD");
        mvc.perform(payForm(paymentId, "4111 1111 1111 1111", "  petar   PETROVIĆ ", "12/29", cvv(PETAR_PAN, 12, 29)))
                .andExpect(status().isSeeOther())
                .andExpect(redirectedUrl("/pay/" + paymentId + "/done"));

        BankTransaction transaction = transactionOf(paymentId);
        assertThat(transaction.getStatus()).isEqualTo(BankTransactionStatus.RESERVED);
        assertThat(transaction.getMaskedPan()).isEqualTo("411111******1111");
        assertThat(transaction.getDebitAmount()).isEqualByComparingTo("240.00");
        assertThat(account("265000000000000011").getReservedAmount().subtract(reservedBefore))
                .isEqualByComparingTo("240.00");
        assertThat(paymentRequestRepository.findByPaymentId(paymentId).orElseThrow().getStatus())
                .isEqualTo(PaymentRequestStatus.COMPLETED);

        RecordedRequest callback = awaitCallback(paymentId, "RESERVED");
        String body = callback.getBody().clone().readUtf8();
        assertThat(callback.getPath()).isEqualTo("/api/v1/plugin-callbacks/CARD");
        assertThat(callback.getHeader("X-Bank-Merchant-Id")).isEqualTo(MERCHANT_ID);
        assertThat(callback.getHeader("X-Signature"))
                .isEqualTo(hmacSigner.sign(HMAC_KEY, callback.getHeader("X-Timestamp") + "." + body));
        assertThat(body).contains("\"maskedPan\":\"411111******1111\"")
                .contains("\"globalTransactionId\":\"" + transaction.getGlobalTransactionId() + "\"")
                .doesNotContain(PETAR_PAN);
        assertThat(auditLogRepository.findAll()).noneMatch(a -> a.getDetails() != null
                && (a.getDetails().contains(PETAR_PAN) || a.getDetails().contains("Petar")));
    }

    @Test
    void donePageForwardsToPspBankReturn() throws Exception {
        String paymentId = createPaymentId("20.00", "RSD");
        mvc.perform(payForm(paymentId, PETAR_PAN, "Petar Petrović", "12/29", cvv(PETAR_PAN, 12, 29)))
                .andExpect(status().isSeeOther())
                .andExpect(redirectedUrl("/pay/" + paymentId + "/done"));
        String returnUrl = "https://localhost:" + PSP.getPort() + "/api/v1/checkout/bank-return?paymentId="
                + paymentId;
        mvc.perform(MockMvcRequestBuilders.get("/pay/" + paymentId + "/done"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(
                        "<meta http-equiv=\"refresh\" content=\"0;url=" + returnUrl + "\">")))
                .andExpect(content().string(containsString("href=\"" + returnUrl + "\"")))
                .andExpect(content().string(containsString("Nastavi")))
                .andExpect(content().string(containsString("Plaćanje je obrađeno. Preusmeravamo vas")))
                .andExpect(content().string(not(containsString("411111"))))
                .andExpect(header().string("Content-Security-Policy", containsString("form-action 'self'")))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("Cache-Control", containsString("no-store")));
    }

    @Test
    void donePageForUnknownPaymentShowsError() throws Exception {
        mvc.perform(MockMvcRequestBuilders.get("/pay/nepostojeci-zahtev-123456/done"))
                .andExpect(status().isNotFound())
                .andExpect(content().string(containsString("Nepoznat zahtev za plaćanje")))
                .andExpect(content().string(not(containsString("http-equiv=\"refresh\""))));
    }

    @Test
    void donePageForUnprocessedPaymentGoesBackToForm() throws Exception {
        String paymentId = createPaymentId("20.00", "RSD");
        mvc.perform(MockMvcRequestBuilders.get("/pay/" + paymentId + "/done"))
                .andExpect(status().isSeeOther())
                .andExpect(redirectedUrl("/pay/" + paymentId));
    }

    @Test
    void faviconIsPublic() throws Exception {
        mvc.perform(MockMvcRequestBuilders.get("/favicon.svg"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<svg")));
        mvc.perform(MockMvcRequestBuilders.get("/favicon.ico"))
                .andExpect(status().isMovedPermanently())
                .andExpect(redirectedUrl("/favicon.svg"));
    }

    @Test
    void insufficientFundsIsDeclined() throws Exception {
        String paymentId = createPaymentId("1000.00", "RSD");
        mvc.perform(payForm(paymentId, ANA_PAN, "Ana Anić", "11/28", cvv(ANA_PAN, 11, 28)))
                .andExpect(status().isSeeOther());
        assertDeclined(paymentId, "INSUFFICIENT_FUNDS");
        assertThat(account("265000000000000012").getReservedAmount()).isEqualByComparingTo("0");
        awaitCallback(paymentId, "DECLINED");
    }

    @Test
    void wrongSecurityCodeIsDeclined() throws Exception {
        String paymentId = createPaymentId("50.00", "RSD");
        String wrong = String.format("%03d", (Integer.parseInt(cvv(PETAR_PAN, 12, 29)) + 1) % 1000);
        mvc.perform(payForm(paymentId, PETAR_PAN, "Petar Petrović", "12/29", wrong)).andExpect(status().isSeeOther());
        assertDeclined(paymentId, "INVALID_CVV");
    }

    @Test
    void expiredCardIsDeclined() throws Exception {
        String paymentId = createPaymentId("50.00", "RSD");
        mvc.perform(payForm(paymentId, JOVAN_PAN, "Jovan Jovanović", "01/25", cvv(JOVAN_PAN, 1, 25)))
                .andExpect(status().isSeeOther());
        assertDeclined(paymentId, "EXPIRED_CARD");
    }

    @Test
    void invalidLuhnIsDeclined() throws Exception {
        String paymentId = createPaymentId("50.00", "RSD");
        mvc.perform(payForm(paymentId, "4111111111111112", "Petar Petrović", "12/29", "123"))
                .andExpect(status().isSeeOther());
        assertDeclined(paymentId, "INVALID_CARD_DATA");
        assertThat(transactionOf(paymentId).getMaskedPan()).isNull();
    }

    @Test
    void wrongHolderNameOrExpiryIsDeclined() throws Exception {
        String first = createPaymentId("50.00", "RSD");
        mvc.perform(payForm(first, PETAR_PAN, "Marko Petrović", "12/29", cvv(PETAR_PAN, 12, 29)))
                .andExpect(status().isSeeOther());
        assertDeclined(first, "INVALID_CARD_DATA");
        String second = createPaymentId("50.00", "RSD");
        mvc.perform(payForm(second, PETAR_PAN, "Petar Petrović", "11/29", cvv(PETAR_PAN, 12, 29)))
                .andExpect(status().isSeeOther());
        assertDeclined(second, "INVALID_CARD_DATA");
    }

    @Test
    void unsupportedBrandIsDeclined() throws Exception {
        String paymentId = createPaymentId("50.00", "RSD");
        mvc.perform(payForm(paymentId, "378282246310005", "Petar Petrović", "12/29", "123"))
                .andExpect(status().isSeeOther());
        assertDeclined(paymentId, "UNSUPPORTED_BRAND");
    }

    @Test
    void secondSubmitOfTheSameFormIsRejected() throws Exception {
        String paymentId = createPaymentId("10.00", "RSD");
        mvc.perform(payForm(paymentId, PETAR_PAN, "Petar Petrović", "12/29", cvv(PETAR_PAN, 12, 29)))
                .andExpect(status().isSeeOther());
        mvc.perform(payForm(paymentId, PETAR_PAN, "Petar Petrović", "12/29", cvv(PETAR_PAN, 12, 29)))
                .andExpect(status().isGone())
                .andExpect(content().string(containsString("Forma za plaćanje više nije važeća")));
        mvc.perform(MockMvcRequestBuilders.get("/pay/" + paymentId))
                .andExpect(status().isGone())
                .andExpect(content().string(containsString("Nazad na prodavca")));
        assertThat(transactionRepository.findAll().stream()
                .filter(t -> t.getPaymentRequestId().equals(requestOf(paymentId).getId()))).hasSize(1);
    }

    @Test
    void postWithoutCsrfTokenIsForbidden() throws Exception {
        String paymentId = createPaymentId("10.00", "RSD");
        mvc.perform(MockMvcRequestBuilders.post("/pay/" + paymentId)
                        .param("pan", PETAR_PAN).param("cardHolderName", "Petar Petrović")
                        .param("expiry", "12/29").param("securityCode", cvv(PETAR_PAN, 12, 29)))
                .andExpect(status().isForbidden());
        assertThat(requestOf(paymentId).isAttemptUsed()).isFalse();
    }

    @Test
    void expiredFormIsRejectedAndReportedAsExpired() throws Exception {
        String paymentId = createPaymentId("10.00", "RSD");
        PaymentRequest request = requestOf(paymentId);
        request.setExpiresAt(Instant.now().minusSeconds(5));
        paymentRequestRepository.save(request);

        mvc.perform(payForm(paymentId, PETAR_PAN, "Petar Petrović", "12/29", cvv(PETAR_PAN, 12, 29)))
                .andExpect(status().isGone());
        assertThat(requestOf(paymentId).getStatus()).isEqualTo(PaymentRequestStatus.EXPIRED);
        assertThat(transactionRepository.findByPaymentRequestId(request.getId())).isEmpty();
        awaitCallback(paymentId, "EXPIRED");
    }

    @Test
    void expiryJobExpiresUnusedForms() throws Exception {
        String paymentId = createPaymentId("10.00", "RSD");
        PaymentRequest request = requestOf(paymentId);
        request.setExpiresAt(Instant.now().minusSeconds(5));
        paymentRequestRepository.save(request);

        expiryJob.run();
        assertThat(requestOf(paymentId).getStatus()).isEqualTo(PaymentRequestStatus.EXPIRED);
        awaitCallback(paymentId, "EXPIRED");
    }

    @Test
    void eurPaymentIsDebitedInRsdByExchangeRate() throws Exception {
        String paymentId = createPaymentId("10.00", "EUR");
        mvc.perform(payForm(paymentId, PETAR_PAN, "Petar Petrović", "12/29", cvv(PETAR_PAN, 12, 29)))
                .andExpect(status().isSeeOther());
        BankTransaction transaction = transactionOf(paymentId);
        assertThat(transaction.getStatus()).isEqualTo(BankTransactionStatus.RESERVED);
        assertThat(transaction.getAmount()).isEqualByComparingTo("10.00");
        assertThat(transaction.getCurrency()).isEqualTo("EUR");
        assertThat(transaction.getDebitAmount()).isEqualByComparingTo("1172.00");
        assertThat(transaction.getDebitCurrency()).isEqualTo("RSD");
        assertThat(transaction.getExchangeRate()).isEqualByComparingTo("117.2");
    }

    @Test
    void concurrentPaymentsNeverExceedBalance() throws Exception {
        TestCard card = createCustomerCard("Paralelni Kupac", new BigDecimal("1000.00"), 10, 30);
        List<String> paymentIds = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            paymentIds.add(createPaymentId("150.00", "RSD"));
        }
        ExecutorService pool = Executors.newFixedThreadPool(10);
        try {
            List<Callable<PaymentFormResult>> tasks = paymentIds.stream()
                    .<Callable<PaymentFormResult>>map(id -> () -> cardPaymentService.pay(id,
                            new CardForm(card.pan(), card.holder(), card.expiry(), card.cvv())))
                    .toList();
            for (Future<PaymentFormResult> result : pool.invokeAll(tasks)) {
                assertThat(result.get()).isEqualTo(PaymentFormResult.PROCESSED);
            }
        } finally {
            pool.shutdown();
        }
        Account account = accountRepository.findById(card.accountId()).orElseThrow();
        long reserved = paymentIds.stream().map(this::transactionOf)
                .filter(t -> t.getStatus() == BankTransactionStatus.RESERVED).count();
        assertThat(account.getReservedAmount()).isLessThanOrEqualTo(account.getBalance());
        assertThat(reserved).isEqualTo(6);
        assertThat(account.getReservedAmount()).isEqualByComparingTo("900.00");
    }

    private PaymentRequest requestOf(String paymentId) {
        return paymentRequestRepository.findByPaymentId(paymentId).orElseThrow();
    }

    private BankTransaction transactionOf(String paymentId) {
        return transactionRepository.findByPaymentRequestId(requestOf(paymentId).getId()).orElseThrow();
    }

    private void assertDeclined(String paymentId, String reason) {
        BankTransaction transaction = transactionOf(paymentId);
        assertThat(transaction.getStatus()).isEqualTo(BankTransactionStatus.DECLINED);
        assertThat(transaction.getDeclineReason()).isEqualTo(reason);
    }
}
