package rs.ac.uns.ftn.sep.crypto;

import org.springframework.boot.SpringApplication;

public class TestCryptoServiceApplication {

	public static void main(String[] args) {
		SpringApplication.from(CryptoServiceApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
