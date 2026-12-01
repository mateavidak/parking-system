package rs.ac.uns.ftn.sep.psp.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import rs.ac.uns.ftn.sep.psp.plugin.HealthStatus;
import rs.ac.uns.ftn.sep.psp.repository.PaymentMethodRepository;
import rs.ac.uns.ftn.sep.psp.support.DashboardTest;
import tools.jackson.databind.JsonNode;

class PluginRegistrationTest extends DashboardTest {

    @Autowired
    private PaymentMethodRepository paymentMethodRepository;

    @Test
    void unavailablePluginIsRejectedAndNothingIsStored() throws Exception {
        doReturn(HealthStatus.DOWN).when(pluginRegistry).checkHealth(anyString());
        String code = uniqueCode("DOWN");
        postAs("/api/v1/admin/payment-methods", superAdminToken(),
                Map.of("code", code, "name", "Nedostupan", "baseUrl", "https://localhost:9999"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Plugin nije dostupan na navedenoj adresi"));
        assertThat(paymentMethodRepository.existsByCode(code)).isFalse();
        verify(pluginRegistry, never()).reload();
    }

    @Test
    void availablePluginIsRegisteredAndRegistryReloaded() throws Exception {
        doReturn(HealthStatus.UP).when(pluginRegistry).checkHealth(anyString());
        String token = superAdminToken();
        String code = uniqueCode("UP");
        postAs("/api/v1/admin/payment-methods", token,
                Map.of("code", code, "name", "Test plugin", "baseUrl", "https://localhost:8446/"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.pluginType").value("REMOTE"))
                .andExpect(jsonPath("$.baseUrl").value("https://localhost:8446"))
                .andExpect(jsonPath("$.active").value(true));
        verify(pluginRegistry, atLeastOnce()).reload();
        assertThat(pluginRegistry.find(code)).isPresent();

        getAs("/api/v1/admin/payment-methods", token)
                .andExpect(jsonPath("$[?(@.code == '" + code + "')].health").value("UP"));

        // Merchants see the new method right away (no restart) and may use any JSON config.
        String merchantToken = fullTokenFor(createMerchantViaApi(token).get("adminUsername").asText());
        getAs("/api/v1/merchant/payment-methods", merchantToken)
                .andExpect(jsonPath("$[?(@.code == '" + code + "')].requiredConfigFields[0]").doesNotExist());

        // Duplicate code
        postAs("/api/v1/admin/payment-methods", token,
                Map.of("code", code, "name", "Test plugin", "baseUrl", "https://localhost:8446"))
                .andExpect(status().isConflict());

        // Global deactivation hides it from merchants and from the registry lookup.
        patchAs("/api/v1/admin/payment-methods/" + code + "/status", token, Map.of("active", false))
                .andExpect(status().isOk());
        assertThat(pluginRegistry.find(code)).isEmpty();
        for (JsonNode node : body(getAs("/api/v1/merchant/payment-methods", merchantToken))) {
            assertThat(node.get("code").asText()).isNotEqualTo(code);
        }
    }

    @Test
    void editingRemotePluginChecksHealth() throws Exception {
        doReturn(HealthStatus.UP).when(pluginRegistry).checkHealth(anyString());
        String token = superAdminToken();
        String code = uniqueCode("EDIT");
        postAs("/api/v1/admin/payment-methods", token,
                Map.of("code", code, "name", "Plugin", "baseUrl", "https://localhost:8446"))
                .andExpect(status().isCreated());
        doReturn(HealthStatus.DOWN).when(pluginRegistry).checkHealth("https://192.168.1.20:8446");
        putAs("/api/v1/admin/payment-methods/" + code, token,
                Map.of("name", "Plugin", "baseUrl", "https://192.168.1.20:8446"))
                .andExpect(status().isUnprocessableContent());
        putAs("/api/v1/admin/payment-methods/" + code, token,
                Map.of("name", "Plugin 2", "baseUrl", "https://127.0.0.1:8446"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Plugin 2"))
                .andExpect(jsonPath("$.baseUrl").value("https://127.0.0.1:8446"));
    }

    @Test
    void invalidPluginInputIs400() throws Exception {
        postAs("/api/v1/admin/payment-methods", superAdminToken(),
                Map.of("code", "lower", "name", "x", "baseUrl", "http://localhost:8446"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(2));
    }

    @Test
    void realHealthCheckOfUnreachableServiceIsDown() {
        assertThat(pluginRegistry.checkHealth("https://localhost:1")).isEqualTo(HealthStatus.DOWN);
    }
}
