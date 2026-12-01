package rs.ac.uns.ftn.sep.paypal;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
class PayPalServiceApplicationTests {

	@Test
	void contextLoads() {
	}

}
