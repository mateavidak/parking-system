package rs.ac.uns.ftn.sep.psp;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;

// Users come from psp_user; the default in-memory user is disabled.
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class PspBackendApplication {

	public static void main(String[] args) {
		SpringApplication.run(PspBackendApplication.class, args);
	}

}
