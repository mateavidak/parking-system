package rs.ac.uns.ftn.sep.psp.merchant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import rs.ac.uns.ftn.sep.psp.domain.MerchantPaymentMethod;
import rs.ac.uns.ftn.sep.psp.repository.MerchantPaymentMethodRepository;
import rs.ac.uns.ftn.sep.psp.support.DashboardTest;
import tools.jackson.databind.JsonNode;

class MerchantPaymentMethodTest extends DashboardTest {

    @Autowired
    private MerchantPaymentMethodRepository merchantPaymentMethodRepository;

    private UUID merchantId;
    private String token;

    @BeforeEach
    void setUp() throws Exception {
        JsonNode merchant = createMerchantViaApi(superAdminToken());
        merchantId = UUID.fromString(merchant.get("merchantId").asText());
        token = fullTokenFor(merchant.get("adminUsername").asText());
    }

    @Test
    void listShowsGloballyActiveMethodsWithRequiredFieldsFromConfiguration() throws Exception {
        getAs("/api/v1/merchant/payment-methods", token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.code == 'CARD')].requiredConfigFields[*]")
                        .value(org.hamcrest.Matchers.containsInAnyOrder("bankMerchantId", "bankHmacKey")))
                .andExpect(jsonPath("$[?(@.code == 'PAYPAL')].requiredConfigFields[*]").value("paypalMerchantEmail"))
                .andExpect(jsonPath("$[?(@.code == 'CARD')].active").value(false))
                .andExpect(jsonPath("$[?(@.code == 'CARD')].configured").value(false));
    }

    @Test
    void activationRequiresUrlsAndConfig() throws Exception {
        putAs("/api/v1/merchant/payment-methods/CARD", token, Map.of("active", true, "config", cardConfig()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Prvo podesite URL-ove za povratak i obaveštenja"));
        putAs("/api/v1/merchant/settings", token, urls()).andExpect(status().isOk());
        putAs("/api/v1/merchant/payment-methods/CARD", token, Map.of("active", true))
                .andExpect(status().isBadRequest());
        putAs("/api/v1/merchant/payment-methods/CARD", token,
                Map.of("active", true, "config", Map.of("bankMerchantId", "X")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].message").value("Polje bankHmacKey je obavezno"));
        putAs("/api/v1/merchant/payment-methods/CARD", token, Map.of("active", true, "config", cardConfig()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.maskedConfig.bankMerchantId").value("BANK-MERCHANT-TEST"))
                .andExpect(jsonPath("$.maskedConfig.bankHmacKey").value("••••"));

        MerchantPaymentMethod stored = merchantPaymentMethodRepository
                .findByMerchantIdAndPaymentMethodCode(merchantId, "CARD").orElseThrow();
        assertThat(stored.getConfigEncrypted()).startsWith("v1:").doesNotContain("very-secret-bank-hmac-key");
    }

    @Test
    void lastActiveMethodCannotBeDeactivated() throws Exception {
        putAs("/api/v1/merchant/settings", token, urls()).andExpect(status().isOk());
        putAs("/api/v1/merchant/payment-methods/CARD", token, Map.of("active", true, "config", cardConfig()))
                .andExpect(status().isOk());
        putAs("/api/v1/merchant/payment-methods/CARD", token, Map.of("active", false))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Klijent mora imati bar jedan aktivan način plaćanja"));

        putAs("/api/v1/merchant/payment-methods/PAYPAL", token,
                Map.of("active", true, "config", Map.of("paypalMerchantEmail", "shop@paypal.test")))
                .andExpect(status().isOk());
        putAs("/api/v1/merchant/payment-methods/CARD", token, Map.of("active", false))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.configured").value(true));
    }

    @Test
    void maskedValueKeepsStoredSecretOnConfigUpdate() throws Exception {
        putAs("/api/v1/merchant/settings", token, urls()).andExpect(status().isOk());
        putAs("/api/v1/merchant/payment-methods/CARD", token, Map.of("active", true, "config", cardConfig()))
                .andExpect(status().isOk());
        putAs("/api/v1/merchant/payment-methods/CARD", token,
                Map.of("active", true, "config", Map.of("bankMerchantId", "NEW-ID", "bankHmacKey", "••••")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.maskedConfig.bankMerchantId").value("NEW-ID"));
        MerchantPaymentMethod stored = merchantPaymentMethodRepository
                .findByMerchantIdAndPaymentMethodCode(merchantId, "CARD").orElseThrow();
        assertThat(secretCipher.decrypt(stored.getConfigEncrypted()))
                .contains("very-secret-bank-hmac-key").contains("NEW-ID");
    }

    @Test
    void parallelDeactivationsCannotDisableAllMethods() throws Exception {
        putAs("/api/v1/merchant/settings", token, urls()).andExpect(status().isOk());
        putAs("/api/v1/merchant/payment-methods/CARD", token, Map.of("active", true, "config", cardConfig()))
                .andExpect(status().isOk());
        putAs("/api/v1/merchant/payment-methods/QR", token, Map.of("active", true, "config", cardConfig()))
                .andExpect(status().isOk());

        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            List<Future<Integer>> results = new ArrayList<>();
            for (String code : List.of("CARD", "QR")) {
                Callable<Integer> call = () -> {
                    start.await();
                    return putAs("/api/v1/merchant/payment-methods/" + code, token, Map.of("active", false))
                            .andReturn().getResponse().getStatus();
                };
                results.add(executor.submit(call));
            }
            start.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> result : results) {
                statuses.add(result.get());
            }
            assertThat(statuses).containsExactlyInAnyOrder(200, 409);
        } finally {
            executor.shutdownNow();
        }
        assertThat(merchantPaymentMethodRepository.countActiveForMerchant(merchantId)).isEqualTo(1);
    }

    @Test
    void settingsRequireHttpsUrls() throws Exception {
        putAs("/api/v1/merchant/settings", token, Map.of("successUrl", "http://shop.test/s",
                "failedUrl", "https://shop.test/f", "errorUrl", "not a url", "webhookUrl", ""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(3));
    }

    @Test
    void unknownOrDisabledMethodIs404() throws Exception {
        putAs("/api/v1/merchant/payment-methods/NOPE", token, Map.of("active", false))
                .andExpect(status().isNotFound());
    }

    @Test
    void transactionsAreReadOnlyAndEmptyForNewMerchant() throws Exception {
        getAs("/api/v1/merchant/transactions?status=SUCCESS&size=5", token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.size").value(5));
        getAs("/api/v1/merchant/transactions?size=1000", token).andExpect(status().isBadRequest());
    }
}
