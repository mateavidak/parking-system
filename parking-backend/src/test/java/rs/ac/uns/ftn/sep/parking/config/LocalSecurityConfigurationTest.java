package rs.ac.uns.ftn.sep.parking.config;

import static org.junit.jupiter.api.Assertions.*;
import java.security.SecureRandom;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import rs.ac.uns.ftn.sep.parking.integration.PspClient;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

class LocalSecurityConfigurationTest {
    private final SecurityConfig config = new SecurityConfig();
    @Test void localGeneratesDifferentKeysAndPreservesExplicitKey() {
        var env = new MockEnvironment(); env.setActiveProfiles("parking-local");
        var first = config.parkingJwtKey("", env); var second = config.parkingJwtKey("", env);
        assertEquals(32, first.getEncoded().length);
        assertFalse(java.util.Arrays.equals(first.getEncoded(), second.getEncoded()));
        byte[] explicit = new byte[32]; new SecureRandom().nextBytes(explicit);
        assertArrayEquals(explicit, config.parkingJwtKey(Base64.getEncoder().encodeToString(explicit), env).getEncoded());
    }
    @Test void rejectsMissingInvalidOrMixedProfileKeys() {
        var nonlocal = new MockEnvironment(); nonlocal.setActiveProfiles("prod");
        assertThrows(IllegalStateException.class, () -> config.parkingJwtKey("", nonlocal));
        assertThrows(IllegalStateException.class, () -> config.parkingJwtKey("invalid!", nonlocal));
        assertThrows(IllegalStateException.class, () -> config.parkingJwtKey(Base64.getEncoder().encodeToString(new byte[31]), nonlocal));
        var mixed = new MockEnvironment(); mixed.setActiveProfiles("parking-local", "prod");
        assertThrows(IllegalStateException.class, () -> config.parkingJwtKey(Base64.getEncoder().encodeToString(new byte[32]), mixed));
    }
    @Test void rejectsEachMissingPspCredentialAtConstruction() {
        var builder = RestClient.builder(); var json = JsonMapper.builder().build();
        assertThrows(IllegalStateException.class, () -> new PspClient(builder, json, "https://localhost", "", "key", "secret"));
        assertThrows(IllegalStateException.class, () -> new PspClient(builder, json, "https://localhost", "merchant", "", "secret"));
        assertThrows(IllegalStateException.class, () -> new PspClient(builder, json, "https://localhost", "merchant", "key", ""));
        assertDoesNotThrow(() -> new PspClient(builder, json, "https://localhost", "merchant", "key", "secret"));
    }
}
