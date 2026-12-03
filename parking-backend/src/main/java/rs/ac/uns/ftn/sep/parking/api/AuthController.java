package rs.ac.uns.ftn.sep.parking.api;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import javax.crypto.SecretKey;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import rs.ac.uns.ftn.sep.parking.domain.AppUser;
import rs.ac.uns.ftn.sep.parking.repository.AppUserRepository;
import rs.ac.uns.ftn.sep.parking.service.AuditService;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
    private final AppUserRepository users;
    private final PasswordEncoder passwords;
    private final AuditService audit;
    private final JwtEncoder encoder;
    public AuthController(AppUserRepository users, PasswordEncoder passwords, AuditService audit, SecretKey parkingJwtKey) {
        this.users = users; this.passwords = passwords; this.audit = audit;
        this.encoder = NimbusJwtEncoder.withSecretKey(parkingJwtKey).algorithm(MacAlgorithm.HS256).build();
    }
    public record Registration(@NotBlank @Size(max = 100) String firstName, @NotBlank @Size(max = 100) String lastName,
            @NotBlank @Email @Size(max = 255) String email, @NotBlank @Size(min = 12) String password) {}
    public record Login(@NotBlank @Email @Size(max = 255) String email, @NotBlank String password) {}
    public record UserView(UUID id, String firstName, String lastName, String email) {}
    public record LoginView(String token, Instant expiresAt, UserView user) {}

    @PostMapping("/register")
    public ResponseEntity<UserView> register(@Valid @RequestBody Registration request) {
        validatePassword(request.password());
        String email = normalizeEmail(request.email());
        if (users.findByEmail(email).isPresent()) throw new ResponseStatusException(HttpStatus.CONFLICT, "Email adresa je već registrovana");
        AppUser user = new AppUser(UUID.randomUUID(), email, passwords.encode(request.password()), request.firstName().trim(), request.lastName().trim(), Instant.now());
        try { users.saveAndFlush(user); }
        catch (DataIntegrityViolationException ex) { throw new ResponseStatusException(HttpStatus.CONFLICT, "Email adresa je već registrovana"); }
        return ResponseEntity.status(HttpStatus.CREATED).body(view(user));
    }

    @PostMapping("/login")
    public LoginView login(@Valid @RequestBody Login request) {
        String email = normalizeEmail(request.email());
        var user = users.findByEmail(email);
        if (request.password().getBytes(StandardCharsets.UTF_8).length > 72 || user.isEmpty() || !passwords.matches(request.password(), user.get().passwordHash)) {
            audit.record(null, "LOGIN", "app_user", null, false, "Neuspešna prijava");
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Neispravna email adresa ili lozinka");
        }
        AppUser found = user.get();
        Instant now = Instant.now();
        Instant expires = now.plusSeconds(3600);
        var claims = JwtClaimsSet.builder().issuer("parking-backend").subject(found.id.toString()).issuedAt(now).expiresAt(expires).claim("role", "USER").build();
        String token = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
        audit.record(found.id.toString(), "LOGIN", "app_user", found.id.toString(), true, null);
        return new LoginView(token, expires, view(found));
    }
    private static String normalizeEmail(String email) { return email.trim().toLowerCase(Locale.ROOT); }
    private static UserView view(AppUser user) { return new UserView(user.id, user.firstName, user.lastName, user.email); }
    private static void validatePassword(String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Lozinka može imati najviše 72 bajta u UTF-8 zapisu");
    }
}
