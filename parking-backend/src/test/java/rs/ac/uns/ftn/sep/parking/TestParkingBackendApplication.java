package rs.ac.uns.ftn.sep.parking;

import org.springframework.boot.SpringApplication;

public class TestParkingBackendApplication {

	public static void main(String[] args) {
		SpringApplication.from(ParkingBackendApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
