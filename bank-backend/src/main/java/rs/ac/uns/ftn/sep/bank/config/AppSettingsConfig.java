package rs.ac.uns.ftn.sep.bank.config;

import java.time.Clock;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
@EnableConfigurationProperties({ SecurityProperties.class, PaymentRequestProperties.class, PspProperties.class,
        CardFormProperties.class, CardBrandProperties.class, DevDataProperties.class })
public class AppSettingsConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
