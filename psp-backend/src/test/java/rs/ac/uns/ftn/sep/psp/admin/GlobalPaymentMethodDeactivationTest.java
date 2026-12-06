package rs.ac.uns.ftn.sep.psp.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import rs.ac.uns.ftn.sep.psp.domain.AuditLog;
import rs.ac.uns.ftn.sep.psp.domain.AuditOutcome;
import rs.ac.uns.ftn.sep.psp.plugin.HealthStatus;
import rs.ac.uns.ftn.sep.psp.repository.MerchantPaymentMethodRepository;
import rs.ac.uns.ftn.sep.psp.repository.PaymentMethodRepository;
import rs.ac.uns.ftn.sep.psp.service.AuditActions;
import rs.ac.uns.ftn.sep.psp.support.DashboardTest;
import tools.jackson.databind.JsonNode;

/**
 * Global deactivation of a payment method by the super admin keeps the rule "every ACTIVE merchant
 * always has at least one active payment method". Every test creates its own merchants and payment
 * methods and restores the global status of each method it changed, so the order does not matter.
 */
class GlobalPaymentMethodDeactivationTest extends DashboardTest {

    private static final String IN_USE =
            "Način plaćanja ne može biti isključen jer bi neki klijenti ostali bez aktivnog načina plaćanja.";

    @Autowired
    private PaymentMethodRepository paymentMethodRepository;
    @Autowired
    private MerchantPaymentMethodRepository merchantPaymentMethodRepository;

    private String adminToken;
    private final Set<String> touchedMethods = new LinkedHashSet<>();

    private record TestClient(UUID id, String merchantCode, String name, String token) {
    }

    @BeforeEach
    void setUp() {
        doReturn(HealthStatus.UP).when(pluginRegistry).checkHealth(anyString());
        adminToken = superAdminToken();
    }

    @AfterEach
    void restoreGlobalStatus() throws Exception {
        doReturn(HealthStatus.UP).when(pluginRegistry).checkHealth(anyString());
        for (String code : touchedMethods) {
            patchAs("/api/v1/admin/payment-methods/" + code + "/status", adminToken, Map.of("active", true))
                    .andExpect(status().isOk());
        }
    }

    @Test
    void merchantWithOnlyThisMethodBlocksDeactivation() throws Exception {
        TestClient client = client("CARD");

        JsonNode problem = body(deactivate("CARD")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(IN_USE)));

        assertThat(affected(problem)).contains(client.merchantCode() + " – " + client.name());
        assertThat(paymentMethodRepository.findByCode("CARD").orElseThrow().isActive()).isTrue();
        assertThat(merchantPaymentMethodRepository.countActiveForMerchant(client.id())).isEqualTo(1);
    }

    @Test
    void merchantWithAnotherActiveMethodDoesNotBlock() throws Exception {
        String first = newMethod();
        String second = newMethod();
        TestClient client = client(first, second);

        deactivate(first).andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));

        assertThat(paymentMethodRepository.findByCode(first).orElseThrow().isActive()).isFalse();
        assertThat(merchantPaymentMethodRepository.countActiveForMerchant(client.id())).isEqualTo(1);
    }

    @Test
    void suspendedMerchantAndMerchantWithoutActiveMethodsDoNotBlock() throws Exception {
        String method = newMethod();
        TestClient suspended = client(method);
        patchAs("/api/v1/admin/merchants/" + suspended.id() + "/status", adminToken, Map.of("status", "SUSPENDED"))
                .andExpect(status().isOk());
        createMerchantViaApi(adminToken); // freshly registered, no active method at all

        deactivate(method).andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
    }

    @Test
    void rejectedDeactivationIsAuditedWithoutMerchantData() throws Exception {
        TestClient client = client("CARD");

        deactivate("CARD").andExpect(status().isConflict());

        List<AuditLog> failures = auditLogRepository.findAll().stream()
                .filter(e -> AuditActions.PAYMENT_METHOD_GLOBAL_STATUS.equals(e.getAction()))
                .filter(e -> "CARD".equals(e.getEntityId()))
                .filter(e -> e.getOutcome() == AuditOutcome.FAILURE)
                .toList();
        assertThat(failures).isNotEmpty();
        AuditLog last = failures.stream()
                .max((a, b) -> a.getCreatedAt().compareTo(b.getCreatedAt())).orElseThrow();
        assertThat(last.getDetails()).matches("active=false rejected; affectedMerchants=\\d+")
                .doesNotContain(client.merchantCode()).doesNotContain(client.name());
    }

    @Test
    void parallelGlobalAndMerchantDeactivationKeepOneActiveMethod() throws Exception {
        for (int round = 0; round < 3; round++) {
            String global = newMethod();
            String own = newMethod();
            TestClient client = client(global, own);

            CountDownLatch start = new CountDownLatch(1);
            ExecutorService executor = Executors.newFixedThreadPool(2);
            try {
                List<Future<Integer>> results = new ArrayList<>();
                results.add(executor.submit(call(start, () -> deactivate(global).andReturn().getResponse().getStatus())));
                results.add(executor.submit(call(start, () -> putAs("/api/v1/merchant/payment-methods/" + own,
                        client.token(), Map.of("active", false)).andReturn().getResponse().getStatus())));
                start.countDown();
                List<Integer> statuses = new ArrayList<>();
                for (Future<Integer> result : results) {
                    statuses.add(result.get());
                }
                assertThat(statuses).containsExactlyInAnyOrder(200, 409);
            } finally {
                executor.shutdownNow();
            }
            assertThat(merchantPaymentMethodRepository.countActiveForMerchant(client.id())).isEqualTo(1);
        }
    }

    private static Callable<Integer> call(CountDownLatch start, Callable<Integer> request) {
        return () -> {
            start.await();
            return request.call();
        };
    }

    private org.springframework.test.web.servlet.ResultActions deactivate(String code) throws Exception {
        touchedMethods.add(code);
        return patchAs("/api/v1/admin/payment-methods/" + code + "/status", adminToken, Map.of("active", false));
    }

    /** A new globally active REMOTE method used only by this test. */
    private String newMethod() throws Exception {
        String code = uniqueCode("GD");
        postAs("/api/v1/admin/payment-methods", adminToken,
                Map.of("code", code, "name", "Test " + code, "baseUrl", "https://localhost:8446"))
                .andExpect(status().isCreated());
        return code;
    }

    /** A new ACTIVE merchant with exactly the given methods active. */
    private TestClient client(String... codes) throws Exception {
        JsonNode created = createMerchantViaApi(adminToken);
        UUID id = UUID.fromString(created.get("merchantId").asText());
        String token = fullTokenFor(created.get("adminUsername").asText());
        putAs("/api/v1/merchant/settings", token, urls()).andExpect(status().isOk());
        for (String code : codes) {
            Map<String, Object> config = "CARD".equals(code) ? cardConfig() : Map.of("account", "test-account");
            putAs("/api/v1/merchant/payment-methods/" + code, token, Map.of("active", true, "config", config))
                    .andExpect(status().isOk());
        }
        String name = merchantRepository.findById(id).orElseThrow().getName();
        return new TestClient(id, created.get("merchantCode").asText(), name, token);
    }

    private static List<String> affected(JsonNode problem) {
        List<String> result = new ArrayList<>();
        problem.get("affectedMerchants")
                .forEach(m -> result.add(m.get("merchantCode").asText() + " – " + m.get("name").asText()));
        return result;
    }
}
