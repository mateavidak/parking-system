package rs.ac.uns.ftn.sep.bank.config;

import java.time.Clock;
import java.util.Arrays;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import rs.ac.uns.ftn.sep.bank.repository.BankMerchantRepository;
import rs.ac.uns.ftn.sep.bank.security.BankApiAuthenticationFilter;
import rs.ac.uns.ftn.sep.bank.security.HmacSigner;
import rs.ac.uns.ftn.sep.bank.security.SecretCipher;
import rs.ac.uns.ftn.sep.bank.service.AuditService;

/**
 * Bank security, one filter chain per group of endpoints:
 * <ol>
 * <li>{@code /api/v1/**} – REST API for the PSP, stateless, HMAC per Z5 ({@link BankApiAuthenticationFilter}).</li>
 * <li>{@code /pay/**}, static resources and the favicon – payment page for the customer: permitAll, CSRF protection
 * of the form and strict headers (CSP, no framing, no caching, no referrer).</li>
 * <li>Everything else – only {@code /actuator/health} and the error page, the rest is denied.</li>
 * </ol>
 */
@Configuration
public class SecurityConfig {

    private static final long HSTS_MAX_AGE_SECONDS = 31_536_000L;
    public static final String[] PAGE_PATHS = { "/pay/**", "/css/**", "/js/**", "/img/**", "/favicon.svg",
            "/favicon.ico" };
    /**
     * CSP of the payment page. {@code form-action} is strictly {@code 'self'}: the form POST is redirected only
     * to {@code /pay/{id}/done} (same origin), which then navigates to the PSP.
     */
    public static final String PAGE_CSP = "default-src 'self'; img-src 'self' data:; style-src 'self'; "
            + "script-src 'self'; frame-ancestors 'none'; form-action 'self'";

    @Bean
    @Order(1)
    SecurityFilterChain apiChain(HttpSecurity http, BankMerchantRepository merchantRepository,
            SecretCipher secretCipher, HmacSigner hmacSigner, AuditService auditService,
            SecurityProperties securityProperties, Clock clock) throws Exception {
        BankApiAuthenticationFilter filter = new BankApiAuthenticationFilter(merchantRepository, secretCipher,
                hmacSigner, auditService, securityProperties, clock);
        hsts(http)
                .securityMatcher("/api/v1/**")
                .csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .cors(Customizer.withDefaults())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .addFilterBefore(filter, AnonymousAuthenticationFilter.class)
                .authorizeHttpRequests(auth -> auth.anyRequest().hasAuthority(BankApiAuthenticationFilter.PSP_API_ROLE))
                .exceptionHandling(ex -> ex.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)));
        return http.build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain paymentPageChain(HttpSecurity http) throws Exception {
        hsts(http)
                .securityMatcher(PAGE_PATHS)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .csrf(Customizer.withDefaults())
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
                .headers(headers -> headers
                        .contentSecurityPolicy(c -> c.policyDirectives(PAGE_CSP))
                        .frameOptions(frame -> frame.deny())
                        .referrerPolicy(referrer -> referrer.policy(ReferrerPolicy.NO_REFERRER))
                        .cacheControl(Customizer.withDefaults()));
        return http.build();
    }

    @Bean
    @Order(3)
    SecurityFilterChain defaultChain(HttpSecurity http) throws Exception {
        hsts(http)
                .csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health", "/error").permitAll()
                        .anyRequest().denyAll())
                .exceptionHandling(ex -> ex.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)));
        return http.build();
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(
            @Value("${app.cors.allowed-origins}") String allowedOrigins) {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .filter(origin -> !origin.isEmpty())
                .toList());
        config.setAllowedMethods(List.of("GET", "POST", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", config);
        return source;
    }

    private static HttpSecurity hsts(HttpSecurity http) throws Exception {
        return http.headers(headers -> headers
                .httpStrictTransportSecurity(hsts -> hsts
                        .includeSubDomains(true)
                        .maxAgeInSeconds(HSTS_MAX_AGE_SECONDS)));
    }
}
