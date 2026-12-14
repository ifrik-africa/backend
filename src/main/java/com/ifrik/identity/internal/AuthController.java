package com.ifrik.identity.internal;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.Clock;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Authentification")
@SecurityRequirements
class AuthController {

    private final AuthService authService;
    private final RefreshTokenService refreshTokens;
    private final Clock clock;

    AuthController(AuthService authService, RefreshTokenService refreshTokens, Clock clock) {
        this.authService = authService;
        this.refreshTokens = refreshTokens;
        this.clock = clock;
    }

    @PostMapping("/register")
    @Operation(summary = "Inscription d'un client (connecté directement)")
    ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(AuthResponse.from(authService.register(request), clock));
    }

    @PostMapping("/login")
    @Operation(summary = "Connexion par e-mail ou téléphone (client, opérateur, admin)")
    AuthResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
        return AuthResponse.from(authService.login(request, http.getRemoteAddr()), clock);
    }

    @PostMapping("/refresh")
    @Operation(summary = "Rotation du jeton de rafraîchissement")
    AuthResponse refresh(@Valid @RequestBody RefreshRequest request) {
        return AuthResponse.from(refreshTokens.rotate(request.refreshToken()), clock);
    }

    @PostMapping("/logout")
    @Operation(summary = "Déconnexion : révoque la famille du jeton de rafraîchissement")
    ResponseEntity<Void> logout(@Valid @RequestBody RefreshRequest request) {
        refreshTokens.revokeFamilyOf(request.refreshToken());
        return ResponseEntity.noContent().build();
    }
}
