package com.ifrik.identity.internal;

import com.ifrik.identity.NewUser;
import com.ifrik.identity.UserSummary;
import com.ifrik.shared.Role;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Inscription d'un client. La connexion, le rafraîchissement et la déconnexion se font chez Keycloak (ADR 0003). */
@RestController
@Tag(name = "Inscription")
@SecurityRequirements
class RegistrationController {

    private final UserDirectoryService directory;

    RegistrationController(UserDirectoryService directory) {
        this.directory = directory;
    }

    record RegisteredUser(UUID id, String displayName, Role role) {
    }

    @PostMapping("/api/v1/auth/register")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Inscription d'un client ; il se connecte ensuite chez Keycloak")
    RegisteredUser register(@Valid @RequestBody RegisterRequest request) {
        String displayName = (request.firstNames().strip() + " " + request.lastName().strip()).strip();
        if (displayName.length() > 120) {
            displayName = displayName.substring(0, 120).strip();
        }
        UserSummary user = directory.createUser(new NewUser(request.email(), request.phone(), displayName,
                request.password(), Role.CLIENT, null));
        return new RegisteredUser(user.id(), user.displayName(), user.role());
    }
}
