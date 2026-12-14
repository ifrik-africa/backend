package com.ifrik.identity.internal;

import com.ifrik.identity.NewUser;
import com.ifrik.identity.UserSummary;
import com.ifrik.shared.Actor;
import com.ifrik.shared.PageResponse;
import com.ifrik.shared.Pagination;
import com.ifrik.shared.Role;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Gestion des comptes par l'admin : liste, création d'un opérateur, activation et désactivation (ADM-01). */
@RestController
@RequestMapping("/api/v1/admin/users")
@Tag(name = "Admin : utilisateurs")
class AdminUserController {

    private final UserDirectoryService directory;

    AdminUserController(UserDirectoryService directory) {
        this.directory = directory;
    }

    record CreateOperatorRequest(@NotBlank @Email @Size(max = 254) String email, @NotBlank @Size(max = 25) String phone,
            @NotBlank @Size(max = 120) String displayName, @NotBlank @Size(min = 8, max = 72) String password) {
    }

    record UpdateUserRequest(@NotNull Boolean enabled, @NotNull Long version) {
    }

    @GetMapping
    @Operation(summary = "Liste des comptes, filtrable par rôle et par texte")
    PageResponse<UserSummary> list(@RequestParam(required = false) Role role,
            @RequestParam(required = false) String q, Pageable pageable) {
        return directory.search(role, q, Pagination.sanitize(pageable, Set.of("createdAt", "displayName", "email"),
                Sort.by(Sort.Direction.DESC, "createdAt")));
    }

    @PostMapping
    @Operation(summary = "Créer un compte opérateur")
    ResponseEntity<UserSummary> createOperator(Actor actor, @Valid @RequestBody CreateOperatorRequest request) {
        UserSummary created = directory.createUser(new NewUser(request.email(), request.phone(),
                request.displayName(), request.password(), Role.OPERATOR, actor.userId()));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PatchMapping("/{id}")
    @Operation(summary = "Activer ou désactiver un compte (la désactivation coupe ses sessions)")
    UserSummary update(Actor actor, @PathVariable UUID id, @Valid @RequestBody UpdateUserRequest request) {
        return directory.setEnabled(id, request.enabled(), request.version(), actor.userId());
    }
}
