package rs.ac.uns.ftn.sep.psp.config;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.security.authorization.AuthorityAuthorizationManager;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.authorization.AuthorizationManagers;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import rs.ac.uns.ftn.sep.psp.api.ProblemDetailWriter;
import rs.ac.uns.ftn.sep.psp.repository.MerchantRepository;
import rs.ac.uns.ftn.sep.psp.repository.PspUserRepository;
import rs.ac.uns.ftn.sep.psp.repository.RequestNonceRepository;
import rs.ac.uns.ftn.sep.psp.security.ApiKeyHasher;
import rs.ac.uns.ftn.sep.psp.security.HmacSigner;
import rs.ac.uns.ftn.sep.psp.security.JwtService;
import rs.ac.uns.ftn.sep.psp.security.MerchantApiAuthenticationFilter;
import rs.ac.uns.ftn.sep.psp.security.SecretCipher;
import rs.ac.uns.ftn.sep.psp.security.TokenScope;
import rs.ac.uns.ftn.sep.psp.security.TokenVersionValidator;
import rs.ac.uns.ftn.sep.psp.service.AuditActions;
import rs.ac.uns.ftn.sep.psp.service.AuditService;

/**
 * PSP security: several stateless filter chains, each for one group of endpoints (PCI DSS 7 –
 * least privilege).
 * <ol>
 * <li>{@code /api/v1/payments/**} – merchant API, API key + HMAC ({@link MerchantApiAuthenticationFilter}).</li>
 * <li>{@code /api/v1/checkout/**}, {@code /api/v1/plugin-callbacks/**}, {@code /actuator/health} – permitAll;
 * controllers protect themselves (one-time payment token, HMAC of the bank / plugin).</li>
 * <li>{@code /api/v1/auth/**} – login and its steps, each step only with the matching token scope.</li>
 * <li>{@code /api/v1/admin/**} (SUPER_ADMIN) and {@code /api/v1/merchant/**} (MERCHANT_ADMIN), FULL scope.</li>
 * <li>Everything else – 401.</li>
 * </ol>
 * <b>Prompt B</b> (card payment) adds controllers under {@code /api/v1/payments}, {@code /api/v1/checkout}
 * and {@code /api/v1/plugin-callbacks} and does NOT change this class.
 */
@Configuration
public class SecurityConfig {

    private static final long HSTS_MAX_AGE_SECONDS = 31_536_000L;
    private static final String LOGIN_PATH = "/api/v1/auth/login";
    private static final String REFRESH_PATH = "/api/v1/auth/refresh";
    private static final String SCOPE_PREFIX = "SCOPE_";
    private static final String ROLE_PREFIX = "ROLE_";

    @Bean
    @Order(1)
    SecurityFilterChain merchantApiChain(HttpSecurity http, MerchantRepository merchantRepository,
            RequestNonceRepository nonceRepository, ApiKeyHasher apiKeyHasher, SecretCipher secretCipher,
            HmacSigner hmacSigner, AuditService auditService, ProblemDetailWriter problemWriter,
            RequestAuthProperties requestAuthProperties, Clock clock) throws Exception {
        MerchantApiAuthenticationFilter filter = new MerchantApiAuthenticationFilter(merchantRepository,
                nonceRepository, apiKeyHasher, secretCipher, hmacSigner, auditService, problemWriter,
                requestAuthProperties, clock);
        common(http, problemWriter, auditService)
                .securityMatcher("/api/v1/payments/**")
                .addFilterBefore(filter, AnonymousAuthenticationFilter.class)
                .authorizeHttpRequests(auth -> auth
                        .anyRequest().hasAuthority(MerchantApiAuthenticationFilter.MERCHANT_API_ROLE));
        return http.build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain publicChain(HttpSecurity http, ProblemDetailWriter problemWriter,
            AuditService auditService) throws Exception {
        common(http, problemWriter, auditService)
                .securityMatcher("/api/v1/checkout/**", "/api/v1/plugin-callbacks/**", "/actuator/health")
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll());
        return http.build();
    }

    @Bean
    @Order(3)
    SecurityFilterChain authChain(HttpSecurity http, ProblemDetailWriter problemWriter, AuditService auditService,
            JwtDecoder jwtDecoder) throws Exception {
        resourceServer(common(http, problemWriter, auditService), jwtDecoder, problemWriter, auditService)
                .securityMatcher("/api/v1/auth/**")
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(LOGIN_PATH).permitAll()
                        .requestMatchers("/api/v1/auth/password").hasAuthority(scope(TokenScope.PASSWORD_CHANGE))
                        .requestMatchers("/api/v1/auth/mfa/setup", "/api/v1/auth/mfa/confirm")
                        .hasAuthority(scope(TokenScope.MFA_SETUP))
                        .requestMatchers("/api/v1/auth/mfa/verify").hasAuthority(scope(TokenScope.MFA_PENDING))
                        .requestMatchers("/api/v1/auth/me", "/api/v1/auth/refresh", "/api/v1/auth/logout")
                        .hasAuthority(scope(TokenScope.FULL))
                        .anyRequest().denyAll());
        return http.build();
    }

    @Bean
    @Order(4)
    SecurityFilterChain dashboardChain(HttpSecurity http, ProblemDetailWriter problemWriter,
            AuditService auditService, JwtDecoder jwtDecoder) throws Exception {
        resourceServer(common(http, problemWriter, auditService), jwtDecoder, problemWriter, auditService)
                .securityMatcher("/api/v1/admin/**", "/api/v1/merchant/**")
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/v1/admin/**").access(fullScopeWithRole("SUPER_ADMIN"))
                        .requestMatchers("/api/v1/merchant/**").access(fullScopeWithRole("MERCHANT_ADMIN"))
                        .anyRequest().denyAll());
        return http.build();
    }

    @Bean
    @Order(5)
    SecurityFilterChain denyAllChain(HttpSecurity http, ProblemDetailWriter problemWriter,
            AuditService auditService) throws Exception {
        common(http, problemWriter, auditService)
                .authorizeHttpRequests(auth -> auth.anyRequest().denyAll());
        return http.build();
    }

    @Bean
    JwtDecoder jwtDecoder(JwtService jwtService, PspUserRepository userRepository, Clock clock) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(jwtService.key())
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(JwtService.ISSUER),
                new TokenVersionValidator(userRepository, clock)));
        return decoder;
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(
            @Value("${app.cors.allowed-origins}") String allowedOrigins) {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .filter(origin -> !origin.isEmpty())
                .toList());
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));
        config.setExposedHeaders(List.of(CorrelationIdFilter.HEADER));

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }

    private static HttpSecurity common(HttpSecurity http, ProblemDetailWriter problemWriter,
            AuditService auditService) throws Exception {
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .cors(Customizer.withDefaults())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(entryPoint(problemWriter, auditService))
                        .accessDeniedHandler(accessDeniedHandler(problemWriter, auditService)))
                .headers(headers -> headers
                        .httpStrictTransportSecurity(hsts -> hsts
                                .includeSubDomains(true)
                                .maxAgeInSeconds(HSTS_MAX_AGE_SECONDS)));
    }

    private static HttpSecurity resourceServer(HttpSecurity http, JwtDecoder jwtDecoder,
            ProblemDetailWriter problemWriter, AuditService auditService) throws Exception {
        return http.oauth2ResourceServer(oauth -> oauth
                .bearerTokenResolver(bearerTokenResolver())
                .authenticationEntryPoint(entryPoint(problemWriter, auditService))
                .jwt(jwt -> jwt
                        .decoder(jwtDecoder)
                        .jwtAuthenticationConverter(jwtAuthenticationConverter())));
    }

    /** Login never uses a bearer token, so a stale token in the browser cannot block it. */
    private static BearerTokenResolver bearerTokenResolver() {
        DefaultBearerTokenResolver delegate = new DefaultBearerTokenResolver();
        return request -> LOGIN_PATH.equals(request.getRequestURI().substring(request.getContextPath().length()))
                ? null
                : delegate.resolve(request);
    }

    /** Authorities: ROLE_{role claim} and SCOPE_{scope claim}. */
    static JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(SecurityConfig::authorities);
        return converter;
    }

    private static Collection<GrantedAuthority> authorities(Jwt jwt) {
        List<GrantedAuthority> authorities = new ArrayList<>(2);
        String role = jwt.getClaimAsString(JwtService.CLAIM_ROLE);
        String scope = jwt.getClaimAsString(JwtService.CLAIM_SCOPE);
        if (role != null) {
            authorities.add(new SimpleGrantedAuthority(ROLE_PREFIX + role));
        }
        if (scope != null) {
            authorities.add(new SimpleGrantedAuthority(SCOPE_PREFIX + scope));
        }
        return authorities;
    }

    private static AuthorizationManager<RequestAuthorizationContext> fullScopeWithRole(String role) {
        return AuthorizationManagers.allOf(
                AuthorityAuthorizationManager.hasRole(role),
                AuthorityAuthorizationManager.hasAuthority(scope(TokenScope.FULL)));
    }

    private static String scope(TokenScope scope) {
        return SCOPE_PREFIX + scope.name();
    }

    /** 401 for a missing or invalid token; a failed token refresh is also audited. */
    private static AuthenticationEntryPoint entryPoint(ProblemDetailWriter problemWriter, AuditService auditService) {
        return (request, response, ex) -> {
            if (REFRESH_PATH.equals(request.getRequestURI().substring(request.getContextPath().length()))) {
                auditService.failure("anonymous", AuditActions.TOKEN_REFRESH, AuditActions.ENTITY_USER, null,
                        "missing, expired or revoked token");
            }
            problemWriter.write(request, response, HttpStatus.UNAUTHORIZED, "Potrebna je prijava");
        };
    }

    private static AccessDeniedHandler accessDeniedHandler(ProblemDetailWriter problemWriter,
            AuditService auditService) {
        return (request, response, ex) -> {
            String actor = request.getUserPrincipal() instanceof JwtAuthenticationToken token
                    ? token.getToken().getSubject()
                    : "anonymous";
            auditService.failure(actor, AuditActions.ACCESS_DENIED, null, null,
                    request.getMethod() + " " + request.getRequestURI());
            problemWriter.write(request, response, HttpStatus.FORBIDDEN, "Nemate pravo pristupa");
        };
    }
}
