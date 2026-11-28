package rs.ac.uns.ftn.sep.psp;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;

// The default in-memory user is excluded: PSP users are introduced together with authentication.
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class PspBackendApplication {

	public static void main(String[] args) {
		SpringApplication.run(PspBackendApplication.class, args);
	}

}
