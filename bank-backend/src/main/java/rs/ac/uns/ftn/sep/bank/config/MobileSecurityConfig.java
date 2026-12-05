package rs.ac.uns.ftn.sep.bank.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class MobileSecurityConfig {
    @Bean
    @Order(0)
    SecurityFilterChain mobileChain(HttpSecurity http, JdbcTemplate jdbc) throws Exception {
        var provider = new DaoAuthenticationProvider(username ->
                jdbc.query("SELECT password_hash FROM bank_mobile_user WHERE username = ?",
                        (row, index) -> User.withUsername(username).password(row.getString(1))
                                .roles("BANK_CUSTOMER").build(), username).stream()
                        .findFirst().orElseThrow(() -> new UsernameNotFoundException("Unknown customer")));
        provider.setPasswordEncoder(new BCryptPasswordEncoder());
        return http.securityMatcher("/mobile/v1/**")
                .authenticationProvider(provider)
                .csrf(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .httpBasic(Customizer.withDefaults())
                .authorizeHttpRequests(auth -> auth.anyRequest().hasRole("BANK_CUSTOMER"))
                .build();
    }
}
