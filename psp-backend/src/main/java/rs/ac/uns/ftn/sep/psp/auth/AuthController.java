package rs.ac.uns.ftn.sep.psp.auth;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import rs.ac.uns.ftn.sep.psp.auth.AuthDtos.ChangePasswordRequest;
import rs.ac.uns.ftn.sep.psp.auth.AuthDtos.CodeRequest;
import rs.ac.uns.ftn.sep.psp.auth.AuthDtos.LoginRequest;
import rs.ac.uns.ftn.sep.psp.auth.AuthDtos.LoginStepResponse;
import rs.ac.uns.ftn.sep.psp.auth.AuthDtos.MeResponse;
import rs.ac.uns.ftn.sep.psp.auth.AuthDtos.MfaSetupResponse;
import rs.ac.uns.ftn.sep.psp.auth.AuthDtos.RefreshResponse;
import rs.ac.uns.ftn.sep.psp.security.CurrentUser;

/** Dashboard login steps. The required token scope of each step is enforced in SecurityConfig. */
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/login")
    LoginStepResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request);
    }

    @PostMapping("/password")
    LoginStepResponse changePassword(@AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody ChangePasswordRequest request) {
        return authService.changePassword(CurrentUser.userId(jwt), request);
    }

    @PostMapping("/mfa/setup")
    MfaSetupResponse setupMfa(@AuthenticationPrincipal Jwt jwt) {
        return authService.setupMfa(CurrentUser.userId(jwt));
    }

    @PostMapping("/mfa/confirm")
    LoginStepResponse confirmMfa(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CodeRequest request) {
        return authService.confirmMfa(CurrentUser.userId(jwt), request.code());
    }

    @PostMapping("/mfa/verify")
    LoginStepResponse verifyMfa(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CodeRequest request) {
        return authService.verifyMfa(CurrentUser.userId(jwt), request.code());
    }

    @GetMapping("/me")
    MeResponse me(@AuthenticationPrincipal Jwt jwt) {
        return authService.me(CurrentUser.userId(jwt));
    }

    @PostMapping("/refresh")
    RefreshResponse refresh(@AuthenticationPrincipal Jwt jwt) {
        return authService.refresh(CurrentUser.userId(jwt));
    }

    @PostMapping("/logout")
    ResponseEntity<Void> logout(@AuthenticationPrincipal Jwt jwt) {
        authService.logout(CurrentUser.userId(jwt));
        return ResponseEntity.noContent().build();
    }
}
