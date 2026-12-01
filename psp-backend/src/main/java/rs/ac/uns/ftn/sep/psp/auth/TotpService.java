package rs.ac.uns.ftn.sep.psp.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.OptionalLong;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;

import dev.samstevens.totp.code.CodeGenerator;
import dev.samstevens.totp.code.DefaultCodeGenerator;
import dev.samstevens.totp.code.HashingAlgorithm;
import dev.samstevens.totp.exceptions.CodeGenerationException;
import dev.samstevens.totp.exceptions.QrGenerationException;
import dev.samstevens.totp.qr.QrData;
import dev.samstevens.totp.qr.ZxingPngQrGenerator;
import dev.samstevens.totp.secret.DefaultSecretGenerator;
import dev.samstevens.totp.util.Utils;
import rs.ac.uns.ftn.sep.psp.config.SecurityProperties;

/**
 * TOTP (RFC 6238) as supported by Google and Microsoft Authenticator: SHA1, 6 digits, 30 s period.
 * Verification returns the matched time step so a code can never be used twice.
 */
@Service
public class TotpService {

    public static final int DIGITS = 6;
    public static final int PERIOD_SECONDS = 30;
    private static final int SECRET_CHARACTERS = 32;
    private static final Pattern CODE_PATTERN = Pattern.compile("^\\d{6}$");

    private final DefaultSecretGenerator secretGenerator = new DefaultSecretGenerator(SECRET_CHARACTERS);
    private final CodeGenerator codeGenerator = new DefaultCodeGenerator(HashingAlgorithm.SHA1, DIGITS);
    private final ZxingPngQrGenerator qrGenerator = new ZxingPngQrGenerator();
    private final SecurityProperties properties;
    private final Clock clock;

    public TotpService(SecurityProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    /** New Base32 secret. */
    public String newSecret() {
        return secretGenerator.generate();
    }

    public String otpauthUri(String secret, String username) {
        return qrData(secret, username).getUri();
    }

    /** PNG QR code of the otpauth URI as a data URI. */
    public String qrCodeDataUri(String secret, String username) {
        try {
            byte[] png = qrGenerator.generate(qrData(secret, username));
            return Utils.getDataUriForImage(png, qrGenerator.getImageMimeType());
        } catch (QrGenerationException ex) {
            throw new IllegalStateException("QR code generation failed", ex);
        }
    }

    public long currentStep() {
        return clock.instant().getEpochSecond() / PERIOD_SECONDS;
    }

    /** Code for a time step (used by tests and diagnostics). */
    public String codeForStep(String secret, long step) {
        try {
            return codeGenerator.generate(secret, step);
        } catch (CodeGenerationException ex) {
            throw new IllegalStateException("TOTP code generation failed", ex);
        }
    }

    /**
     * Returns the matched time step when the code is valid within the allowed drift and newer than
     * {@code lastUsedStep}; otherwise empty.
     */
    public OptionalLong verify(String secret, String code, Long lastUsedStep) {
        if (secret == null || code == null || !CODE_PATTERN.matcher(code).matches()) {
            return OptionalLong.empty();
        }
        long current = currentStep();
        int drift = properties.totpAllowedDriftSteps();
        byte[] given = code.getBytes(StandardCharsets.US_ASCII);
        long matched = -1;
        for (long step = current - drift; step <= current + drift; step++) {
            byte[] expected = codeForStep(secret, step).getBytes(StandardCharsets.US_ASCII);
            if (MessageDigest.isEqual(expected, given) && matched < 0) {
                matched = step;
            }
        }
        if (matched < 0 || (lastUsedStep != null && matched <= lastUsedStep)) {
            return OptionalLong.empty();
        }
        return OptionalLong.of(matched);
    }

    private QrData qrData(String secret, String username) {
        return new QrData.Builder()
                .label(username)
                .secret(secret)
                .issuer(properties.totpIssuer())
                .algorithm(HashingAlgorithm.SHA1)
                .digits(DIGITS)
                .period(PERIOD_SECONDS)
                .build();
    }
}
