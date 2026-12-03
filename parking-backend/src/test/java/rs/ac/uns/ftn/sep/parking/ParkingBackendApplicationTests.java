package rs.ac.uns.ftn.sep.parking;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
class ParkingBackendApplicationTests {
	@DynamicPropertySource
	static void jwtSecret(DynamicPropertyRegistry registry) {
		byte[] random = new byte[32];
		new java.security.SecureRandom().nextBytes(random);
		String secret = java.util.Base64.getEncoder().encodeToString(random);
		registry.add("PARKING_JWT_SECRET", () -> secret);
		registry.add("PARKING_PSP_MERCHANT_ID", () -> "test-merchant");
		registry.add("PARKING_PSP_API_KEY", () -> secret);
		registry.add("PARKING_PSP_SHARED_SECRET", () -> secret);
	}

	@Test
	void contextLoads() {
	}

}

