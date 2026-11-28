package rs.ac.uns.ftn.sep.parking;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication(exclude = org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration.class)
public class ParkingBackendApplication {

	public static void main(String[] args) {
		SpringApplication.run(ParkingBackendApplication.class, args);
	}

}
