package rs.ac.uns.ftn.sep.parking;

import static org.junit.jupiter.api.Assertions.*;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import rs.ac.uns.ftn.sep.parking.integration.PspClient;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@ActiveProfiles("parking-local")
class ExplicitStartupIntegrationTest {
    private static final byte[] KEY = new byte[32];
    static { new SecureRandom().nextBytes(KEY); }
    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry) {
        registry.add("PARKING_JWT_SECRET", () -> Base64.getEncoder().encodeToString(KEY));
        registry.add("PARKING_PSP_MERCHANT_ID", () -> "explicit-merchant");
        registry.add("PARKING_PSP_API_KEY", () -> "explicit-test-key");
        registry.add("PARKING_PSP_SHARED_SECRET", () -> "explicit-test-secret");
    }
    @Autowired SecretKey key;
    @Autowired Environment environment;
    @Autowired PspClient psp;
    @Test void explicitConfigurationOverridesLocalDefaults() {
        assertArrayEquals(KEY, key.getEncoded());
        assertEquals("explicit-merchant", environment.getProperty("PARKING_PSP_MERCHANT_ID"));
        assertEquals("explicit-test-key", environment.getProperty("PARKING_PSP_API_KEY"));
        assertEquals("explicit-test-secret", environment.getProperty("PARKING_PSP_SHARED_SECRET"));
        assertNotNull(psp);
    }
}
