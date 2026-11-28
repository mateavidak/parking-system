package rs.ac.uns.ftn.sep.psp;

import org.springframework.boot.SpringApplication;

public class TestPspBackendApplication {

	public static void main(String[] args) {
		SpringApplication.from(PspBackendApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
