package rs.ac.uns.ftn.sep.psp.security;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import rs.ac.uns.ftn.sep.psp.api.ProblemDetailWriter;
import rs.ac.uns.ftn.sep.psp.config.RequestAuthProperties;
import rs.ac.uns.ftn.sep.psp.domain.Merchant;
import rs.ac.uns.ftn.sep.psp.repository.MerchantRepository;
import rs.ac.uns.ftn.sep.psp.repository.RequestNonceRepository;
import rs.ac.uns.ftn.sep.psp.service.AuditActions;
import rs.ac.uns.ftn.sep.psp.service.AuditService;

/**
 * Authenticates merchant API requests on {@code /api/v1/payments/**} (Z3): merchant code, API key,
 * timestamp window, one-time nonce and HMAC-SHA256 signature of
 * {@code X-Timestamp + "." + X-Nonce + "." + rawBody}.
 * <p>
 * The body is read once and cached, so controllers can read it again ({@code @RequestBody}), and
 * the raw body is also available as request attribute {@link #RAW_BODY_ATTRIBUTE}. On success a
 * {@link MerchantPrincipal} is put into the SecurityContext. Every failure returns 401 with a generic
 * message and writes an audit FAILURE entry with the internal reason.
 */
public class MerchantApiAuthenticationFilter extends OncePerRequestFilter {

    public static final String HEADER_MERCHANT_ID = "X-Merchant-Id";
    public static final String HEADER_API_KEY = "X-Api-Key";
    public static final String HEADER_TIMESTAMP = "X-Timestamp";
    public static final String HEADER_NONCE = "X-Nonce";
    public static final String HEADER_SIGNATURE = "X-Signature";
    /** Raw request body (String, UTF-8) exactly as it was signed. */
    public static final String RAW_BODY_ATTRIBUTE = MerchantApiAuthenticationFilter.class.getName() + ".RAW_BODY";
    public static final String MERCHANT_API_ROLE = "ROLE_MERCHANT_API";

    private static final Logger log = LoggerFactory.getLogger(MerchantApiAuthenticationFilter.class);
    private static final String FAILURE_MESSAGE = "Neuspešna autentifikacija zahteva";
    private static final Pattern NONCE_PATTERN =
            Pattern.compile("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");
    private static final Pattern MERCHANT_CODE_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{1,50}$");

    private final MerchantRepository merchantRepository;
    private final RequestNonceRepository nonceRepository;
    private final ApiKeyHasher apiKeyHasher;
    private final SecretCipher secretCipher;
    private final HmacSigner hmacSigner;
    private final AuditService auditService;
    private final ProblemDetailWriter problemWriter;
    private final RequestAuthProperties properties;
    private final Clock clock;
    private final SecurityContextHolderStrategy contextHolder = SecurityContextHolder.getContextHolderStrategy();

    public MerchantApiAuthenticationFilter(MerchantRepository merchantRepository,
            RequestNonceRepository nonceRepository, ApiKeyHasher apiKeyHasher, SecretCipher secretCipher,
            HmacSigner hmacSigner, AuditService auditService, ProblemDetailWriter problemWriter,
            RequestAuthProperties properties, Clock clock) {
        this.merchantRepository = merchantRepository;
        this.nonceRepository = nonceRepository;
        this.apiKeyHasher = apiKeyHasher;
        this.secretCipher = secretCipher;
        this.hmacSigner = hmacSigner;
        this.auditService = auditService;
        this.problemWriter = problemWriter;
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String merchantCode = request.getHeader(HEADER_MERCHANT_ID);
        String actor = merchantCode != null && MERCHANT_CODE_PATTERN.matcher(merchantCode).matches()
                ? merchantCode : "unknown";

        byte[] body = readBody(request);
        if (body == null) {
            reject(request, response, actor, null, "body too large");
            return;
        }
        String rawBody = new String(body, StandardCharsets.UTF_8);
        String apiKey = request.getHeader(HEADER_API_KEY);
        String timestampHeader = request.getHeader(HEADER_TIMESTAMP);
        String nonce = request.getHeader(HEADER_NONCE);
        String signature = request.getHeader(HEADER_SIGNATURE);

        if (isBlank(merchantCode) || isBlank(apiKey) || isBlank(timestampHeader) || isBlank(nonce)
                || isBlank(signature)) {
            reject(request, response, actor, null, "missing authentication headers");
            return;
        }
        Optional<Merchant> found = MERCHANT_CODE_PATTERN.matcher(merchantCode).matches()
                ? merchantRepository.findByMerchantCode(merchantCode)
                : Optional.empty();
        if (found.isEmpty()) {
            reject(request, response, actor, null, "unknown merchant");
            return;
        }
        Merchant merchant = found.get();
        if (!merchant.isActive()) {
            reject(request, response, actor, merchant, "merchant suspended");
            return;
        }
        if (!apiKeyHasher.matches(apiKey, merchant.getApiKeyHash())) {
            reject(request, response, actor, merchant, "invalid API key");
            return;
        }
        long timestamp;
        try {
            timestamp = Long.parseLong(timestampHeader.trim());
        } catch (NumberFormatException ex) {
            reject(request, response, actor, merchant, "invalid timestamp");
            return;
        }
        long now = clock.instant().getEpochSecond();
        long window = properties.timestampWindowSeconds();
        if (Math.abs(now - timestamp) > window) {
            reject(request, response, actor, merchant, "timestamp outside allowed window");
            return;
        }
        if (!NONCE_PATTERN.matcher(nonce).matches()) {
            reject(request, response, actor, merchant, "invalid nonce format");
            return;
        }
        String message = timestampHeader.trim() + "." + nonce + "." + rawBody;
        String sharedSecret;
        try {
            sharedSecret = secretCipher.decrypt(merchant.getWebhookSecretEncrypted());
        } catch (SecretCipher.SecretCipherException ex) {
            log.error("Shared secret of merchant {} cannot be decrypted", merchant.getMerchantCode());
            reject(request, response, actor, merchant, "shared secret unavailable");
            return;
        }
        if (!hmacSigner.verify(sharedSecret, message, signature)) {
            reject(request, response, actor, merchant, "invalid signature");
            return;
        }
        // The nonce is stored only after the signature check, so it cannot be burned by a third party.
        Instant nonceExpiresAt = Instant.ofEpochSecond(Math.max(now, timestamp) + window);
        if (nonceRepository.insertIfAbsent(merchant.getId(), nonce, nonceExpiresAt) == 0) {
            reject(request, response, actor, merchant, "replayed nonce");
            return;
        }

        MerchantPrincipal principal = new MerchantPrincipal(merchant.getId(), merchant.getMerchantCode());
        UsernamePasswordAuthenticationToken authentication = UsernamePasswordAuthenticationToken.authenticated(
                principal, null, List.of(new SimpleGrantedAuthority(MERCHANT_API_ROLE)));
        SecurityContext context = contextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        contextHolder.setContext(context);

        CachedBodyHttpServletRequest wrapped = new CachedBodyHttpServletRequest(request, body);
        wrapped.setAttribute(RAW_BODY_ATTRIBUTE, rawBody);
        auditService.success(merchant.getMerchantCode(), AuditActions.MERCHANT_API_AUTH,
                AuditActions.ENTITY_MERCHANT, merchant.getId(),
                request.getMethod() + " " + request.getRequestURI());
        try {
            chain.doFilter(wrapped, response);
        } finally {
            contextHolder.clearContext();
        }
    }

    /** Reads the whole body, or returns null when it exceeds the configured limit. */
    private byte[] readBody(HttpServletRequest request) throws IOException {
        int max = properties.maxBodyBytes();
        try (InputStream in = request.getInputStream()) {
            byte[] bytes = in.readNBytes(max + 1);
            return bytes.length > max ? null : bytes;
        }
    }

    private void reject(HttpServletRequest request, HttpServletResponse response, String actor, Merchant merchant,
            String reason) throws IOException {
        auditService.failure(actor, AuditActions.MERCHANT_API_AUTH, AuditActions.ENTITY_MERCHANT,
                merchant == null ? null : merchant.getId(),
                reason + "; " + request.getMethod() + " " + request.getRequestURI());
        problemWriter.write(request, response, HttpStatus.UNAUTHORIZED, FAILURE_MESSAGE);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
