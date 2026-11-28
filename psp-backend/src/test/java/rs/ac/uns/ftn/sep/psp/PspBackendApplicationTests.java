package rs.ac.uns.ftn.sep.psp;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
class PspBackendApplicationTests {

	@Test
	void contextLoads() {
	}

}
