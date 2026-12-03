package rs.ac.uns.ftn.sep.parking.config;

import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.boot.restclient.autoconfigure.RestClientBuilderConfigurer;
import org.springframework.boot.ssl.SslBundles;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Scope;
import org.springframework.web.client.RestClient;

/**
 * Outbound HTTPS client configuration. Every RestClient trusts only the CA from the
 * "client" SSL bundle; certificate and hostname verification are always enabled.
 */
@Configuration
public class HttpClientConfig {

    public static final String CLIENT_SSL_BUNDLE = "client";

    @Bean
    @Scope("prototype")
    RestClient.Builder restClientBuilder(RestClientBuilderConfigurer configurer, SslBundles sslBundles) {
        HttpClientSettings settings = HttpClientSettings.ofSslBundle(sslBundles.getBundle(CLIENT_SSL_BUNDLE))
                .withTimeouts(java.time.Duration.ofSeconds(5), java.time.Duration.ofSeconds(5));
        return configurer.configure(RestClient.builder())
                .requestFactory(ClientHttpRequestFactoryBuilder.detect().build(settings));
    }
}

