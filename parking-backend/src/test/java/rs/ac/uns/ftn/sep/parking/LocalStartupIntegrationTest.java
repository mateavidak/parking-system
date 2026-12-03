package rs.ac.uns.ftn.sep.parking;

import static org.junit.jupiter.api.Assertions.*;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@ActiveProfiles("parking-local")
@TestPropertySource(properties = "PARKING_JWT_SECRET=")
class LocalStartupIntegrationTest {
    @Autowired SecretKey key;
    @Autowired Environment environment;
    @Test void localContextStartsWithGeneratedKeyAndPspDefaults() {
        assertEquals(32, key.getEncoded().length);
        assertEquals("PARKING", environment.getProperty("PARKING_PSP_MERCHANT_ID"));
        assertEquals("dev-parking-api-key-0123456789abcdef", environment.getProperty("PARKING_PSP_API_KEY"));
        assertEquals("dev-parking-shared-secret-0123456789", environment.getProperty("PARKING_PSP_SHARED_SECRET"));
    }
}
