package rs.ac.uns.ftn.sep.paypal;

import org.springframework.boot.SpringApplication;

public class TestPayPalServiceApplication {

	public static void main(String[] args) {
		SpringApplication.from(PayPalServiceApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
