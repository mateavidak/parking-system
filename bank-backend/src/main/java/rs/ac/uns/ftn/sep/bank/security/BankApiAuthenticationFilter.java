package rs.ac.uns.ftn.sep.bank.security;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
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
import rs.ac.uns.ftn.sep.bank.config.SecurityProperties;
import rs.ac.uns.ftn.sep.bank.domain.BankMerchant;
import rs.ac.uns.ftn.sep.bank.repository.BankMerchantRepository;
import rs.ac.uns.ftn.sep.bank.service.AuditActions;
import rs.ac.uns.ftn.sep.bank.service.AuditService;

/**
 * Authenticates PSP requests on {@code /api/v1/**} (Z5): headers X-Bank-Merchant-Id, X-Timestamp
 * (Unix seconds, window +-{@code app.security.timestamp-window-seconds}) and
 * X-Signature = hex(HMAC-SHA256(bankHmacKey, X-Timestamp + "." + P)), where P is the raw body for
 * POST and the path with the query string for GET. Every failure returns 401 and writes an audit
 * FAILURE entry with the internal reason.
 */
public class BankApiAuthenticationFilter extends OncePerRequestFilter {

    public static final String HEADER_MERCHANT_ID = "X-Bank-Merchant-Id";
    public static final String HEADER_TIMESTAMP = "X-Timestamp";
    public static final String HEADER_SIGNATURE = "X-Signature";
    public static final String PSP_API_ROLE = "ROLE_PSP_API";

    private static final Logger log = LoggerFactory.getLogger(BankApiAuthenticationFilter.class);
    private static final Pattern MERCHANT_ID_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{1,50}$");
    private static final String FAILURE_BODY =
            "{\"type\":\"about:blank\",\"title\":\"Unauthorized\",\"status\":401,"
                    + "\"detail\":\"Neuspešna autentifikacija zahteva\"}";

    private final BankMerchantRepository merchantRepository;
    private final SecretCipher secretCipher;
    private final HmacSigner hmacSigner;
    private final AuditService auditService;
    private final SecurityProperties properties;
    private final Clock clock;
    private final SecurityContextHolderStrategy contextHolder = SecurityContextHolder.getContextHolderStrategy();

    public BankApiAuthenticationFilter(BankMerchantRepository merchantRepository, SecretCipher secretCipher,
            HmacSigner hmacSigner, AuditService auditService, SecurityProperties properties, Clock clock) {
        this.merchantRepository = merchantRepository;
        this.secretCipher = secretCipher;
        this.hmacSigner = hmacSigner;
        this.auditService = auditService;
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String merchantId = request.getHeader(HEADER_MERCHANT_ID);
        String actor = merchantId != null && MERCHANT_ID_PATTERN.matcher(merchantId).matches() ? merchantId : "unknown";
        byte[] body = readBody(request);
        if (body == null) {
            reject(request, response, actor, null, "body too large");
            return;
        }
        String timestampHeader = request.getHeader(HEADER_TIMESTAMP);
        String signature = request.getHeader(HEADER_SIGNATURE);
        if (isBlank(merchantId) || isBlank(timestampHeader) || isBlank(signature)) {
            reject(request, response, actor, null, "missing authentication headers");
            return;
        }
        Optional<BankMerchant> found = MERCHANT_ID_PATTERN.matcher(merchantId).matches()
                ? merchantRepository.findByMerchantId(merchantId)
                : Optional.empty();
        if (found.isEmpty()) {
            reject(request, response, actor, null, "unknown bank merchant");
            return;
        }
        BankMerchant merchant = found.get();
        if (!merchant.isActive()) {
            reject(request, response, actor, merchant, "bank merchant suspended");
            return;
        }
        long timestamp;
        try {
            timestamp = Long.parseLong(timestampHeader.trim());
        } catch (NumberFormatException ex) {
            reject(request, response, actor, merchant, "invalid timestamp");
            return;
        }
        if (Math.abs(clock.instant().getEpochSecond() - timestamp) > properties.timestampWindowSeconds()) {
            reject(request, response, actor, merchant, "timestamp outside allowed window");
            return;
        }
        String signedPart = HttpMethod.GET.matches(request.getMethod())
                ? pathWithQuery(request)
                : new String(body, StandardCharsets.UTF_8);
        String key;
        try {
            key = secretCipher.decrypt(merchant.getHmacKeyEncrypted());
        } catch (SecretCipher.SecretCipherException ex) {
            log.error("HMAC key of bank merchant {} cannot be decrypted", merchant.getMerchantId());
            reject(request, response, actor, merchant, "hmac key unavailable");
            return;
        }
        if (!hmacSigner.verify(key, timestampHeader.trim() + "." + signedPart, signature)) {
            reject(request, response, actor, merchant, "invalid signature");
            return;
        }

        BankMerchantPrincipal principal = new BankMerchantPrincipal(merchant.getId(), merchant.getMerchantId());
        SecurityContext context = contextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(principal, null,
                List.of(new SimpleGrantedAuthority(PSP_API_ROLE))));
        contextHolder.setContext(context);
        auditService.success(merchant.getMerchantId(), AuditActions.PSP_API_AUTH, AuditActions.ENTITY_BANK_MERCHANT,
                merchant.getId(), request.getMethod() + " " + request.getRequestURI());
        try {
            chain.doFilter(new CachedBodyHttpServletRequest(request, body), response);
        } finally {
            contextHolder.clearContext();
        }
    }

    /** Path and the raw (still URL-encoded) query string exactly as sent by the PSP. */
    static String pathWithQuery(HttpServletRequest request) {
        String query = request.getQueryString();
        return request.getRequestURI() + (query == null || query.isEmpty() ? "" : "?" + query);
    }

    private byte[] readBody(HttpServletRequest request) throws IOException {
        int max = properties.maxBodyBytes();
        try (InputStream in = request.getInputStream()) {
            byte[] bytes = in.readNBytes(max + 1);
            return bytes.length > max ? null : bytes;
        }
    }

    private void reject(HttpServletRequest request, HttpServletResponse response, String actor,
            BankMerchant merchant, String reason) throws IOException {
        auditService.failure(actor, AuditActions.PSP_API_AUTH, AuditActions.ENTITY_BANK_MERCHANT,
                merchant == null ? null : merchant.getId(), reason + "; " + request.getMethod() + " "
                        + request.getRequestURI());
        response.setStatus(HttpStatus.UNAUTHORIZED.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(FAILURE_BODY);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
