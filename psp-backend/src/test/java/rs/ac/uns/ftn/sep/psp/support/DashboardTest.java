package rs.ac.uns.ftn.sep.psp.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import rs.ac.uns.ftn.sep.psp.auth.TotpService;
import rs.ac.uns.ftn.sep.psp.domain.PspUser;
import rs.ac.uns.ftn.sep.psp.domain.UserRole;
import rs.ac.uns.ftn.sep.psp.repository.PspUserRepository;
import rs.ac.uns.ftn.sep.psp.security.JwtService;
import rs.ac.uns.ftn.sep.psp.security.TokenScope;
import tools.jackson.databind.JsonNode;

/** Helpers for dashboard API tests. */
public abstract class DashboardTest extends IntegrationTest {

    protected static final String STRONG_PASSWORD = "Nova#Lozinka2026";

    @Autowired
    protected PspUserRepository userRepository;
    @Autowired
    protected JwtService jwtService;
    @Autowired
    protected TotpService totpService;
    @Autowired
    protected PasswordEncoder passwordEncoder;

    /** A fresh super admin with a FULL access token. */
    protected String superAdminToken() {
        PspUser user = new PspUser();
        user.setUsername(unique("sa"));
        user.setEmail(user.getUsername() + "@psp.test");
        user.setPasswordHash(passwordEncoder.encode(UUID.randomUUID().toString()));
        user.setRole(UserRole.SUPER_ADMIN);
        user.setMustChangePassword(false);
        user.setMfaEnabled(true);
        return jwtService.issue(userRepository.save(user), TokenScope.FULL).token();
    }

    /** FULL access token of an existing user (as if the MFA login had been completed). */
    protected String fullTokenFor(String username) {
        return jwtService.issue(userRepository.findByUsername(username).orElseThrow(), TokenScope.FULL).token();
    }

    /** Registers a merchant through the admin API and returns the one-time response. */
    protected JsonNode createMerchantViaApi(String adminToken) throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Map<String, Object> body = Map.of("name", "Web shop " + suffix, "adminUsername", "admin-" + suffix,
                "adminEmail", "admin-" + suffix + "@shop.test");
        String response = perform(post("/api/v1/admin/merchants"), adminToken, body)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(response);
    }

    protected ResultActions perform(MockHttpServletRequestBuilder request, String token, Object body)
            throws Exception {
        if (token != null) {
            request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        return mvc.perform(request);
    }

    protected ResultActions getAs(String path, String token) throws Exception {
        return perform(get(path), token, null);
    }

    protected ResultActions postAs(String path, String token, Object body) throws Exception {
        return perform(post(path), token, body);
    }

    protected ResultActions putAs(String path, String token, Object body) throws Exception {
        return perform(put(path), token, body);
    }

    protected ResultActions patchAs(String path, String token, Object body) throws Exception {
        return perform(patch(path), token, body);
    }

    protected JsonNode body(ResultActions actions) throws Exception {
        return json.readTree(actions.andReturn().getResponse().getContentAsString());
    }

    protected String currentCode(String secret) {
        return totpService.codeForStep(secret, totpService.currentStep());
    }

    protected String nextCode(String secret) {
        return totpService.codeForStep(secret, totpService.currentStep() + 1);
    }

    protected static String uniqueCode(String prefix) {
        return prefix + "_" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    protected static Map<String, Object> urls() {
        return Map.of("successUrl", "https://shop.test/success", "failedUrl", "https://shop.test/failed",
                "errorUrl", "https://shop.test/error", "webhookUrl", "https://shop.test/api/notifications");
    }

    protected static Map<String, Object> cardConfig() {
        return Map.of("bankMerchantId", "BANK-MERCHANT-TEST", "bankHmacKey", "very-secret-bank-hmac-key");
    }
}
