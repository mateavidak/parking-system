package rs.ac.uns.ftn.sep.psp.plugin;

import java.time.Duration;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.boot.ssl.SslBundles;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import rs.ac.uns.ftn.sep.psp.config.HttpClientConfig;

/**
 * Registry of payment methods. The source of truth is the {@code payment_method} table, so a
 * new REMOTE payment method is added by deploying its service, inserting a row and calling
 * {@link #reload()}, without restarting the PSP.
 */
@Component
public class PaymentPluginRegistry {

    private static final Logger log = LoggerFactory.getLogger(PaymentPluginRegistry.class);
    private static final Duration HEALTH_TIMEOUT = Duration.ofSeconds(3);
    private static final String SELECT_METHODS =
            "SELECT code, name, plugin_type, base_url, active FROM payment_method ORDER BY code";

    private final JdbcTemplate jdbcTemplate;
    private final RestClient healthClient;

    /** Last successfully loaded snapshot; replaced atomically on every reload. */
    private volatile List<RegisteredPaymentMethod> methods = List.of();

    public PaymentPluginRegistry(JdbcTemplate jdbcTemplate, RestClient.Builder restClientBuilder,
            SslBundles sslBundles) {
        this.jdbcTemplate = jdbcTemplate;
        HttpClientSettings settings = HttpClientSettings
                .ofSslBundle(sslBundles.getBundle(HttpClientConfig.CLIENT_SSL_BUNDLE))
                .withTimeouts(HEALTH_TIMEOUT, HEALTH_TIMEOUT);
        this.healthClient = restClientBuilder
                .requestFactory(ClientHttpRequestFactoryBuilder.detect().build(settings))
                .build();
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        reload();
    }

    /**
     * Re-reads payment methods from the database, replaces the in-memory snapshot and checks
     * the health of REMOTE plugins. Never throws: if the database cannot be read, the previous
     * snapshot is kept and a warning is logged.
     */
    public synchronized void reload() {
        List<RegisteredPaymentMethod> loaded;
        try {
            loaded = List.copyOf(jdbcTemplate.query(SELECT_METHODS, (rs, rowNum) ->
                    new RegisteredPaymentMethod(
                            rs.getString("code"),
                            rs.getString("name"),
                            rs.getString("plugin_type"),
                            rs.getString("base_url"),
                            rs.getBoolean("active"))));
        } catch (RuntimeException ex) {
            log.warn("Payment method registry could not be loaded, keeping {} previously loaded methods: {}",
                    methods.size(), rootCauseMessage(ex));
            return;
        }
        methods = loaded;
        log.info("Registered payment methods: {}", loaded.size());
        for (RegisteredPaymentMethod method : loaded) {
            log.info("Payment method code={} plugin_type={} active={}",
                    method.code(), method.pluginType(), method.active());
            if (method.isRemote()) {
                checkHealth(method);
            }
        }
    }

    /** Returns the most recently loaded, immutable list of payment methods. */
    public List<RegisteredPaymentMethod> getAll() {
        return methods;
    }

    private static String rootCauseMessage(Throwable ex) {
        Throwable root = ex;
        while (root.getCause() != null) {
            root = root.getCause();
        }
        return root.getMessage() != null ? root.getMessage() : root.getClass().getSimpleName();
    }

    private void checkHealth(RegisteredPaymentMethod method) {
        String url = method.baseUrl() + "/actuator/health";
        try {
            healthClient.get().uri(url).retrieve().toBodilessEntity();
            log.info("Payment method {} health {} -> UP", method.code(), url);
        } catch (RuntimeException ex) {
            log.warn("Payment method {} health {} -> nedostupan ({})", method.code(), url, rootCauseMessage(ex));
        }
    }
}
