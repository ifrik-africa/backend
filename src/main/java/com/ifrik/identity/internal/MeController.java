package com.ifrik.identity.internal;

import com.ifrik.identity.KycStatusProvider;
import com.ifrik.shared.Actor;
import com.ifrik.shared.ApiException;
import com.ifrik.shared.ErrorCode;
import com.ifrik.shared.Role;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Profil")
class MeController {

    /** Statut affiché quand le client n'a pas encore de dossier KYC (non stocké, ADR 0002). */
    static final String KYC_NOT_SUBMITTED = "NOT_SUBMITTED";

    private final AppUserRepository users;
    private final ObjectProvider<KycStatusProvider> kycStatus;

    MeController(AppUserRepository users, ObjectProvider<KycStatusProvider> kycStatus) {
        this.users = users;
        this.kycStatus = kycStatus;
    }

    record MeResponse(UUID id, String email, String phone, String displayName, Role role, String kycStatus) {
    }

    @GetMapping("/api/v1/me")
    @Operation(summary = "Profil de l'utilisateur connecté, avec le statut KYC résumé pour un client")
    MeResponse me(Actor actor) {
        AppUser user = users.findById(actor.userId()).orElseThrow(() -> new ApiException(ErrorCode.UNAUTHENTICATED));
        String status = null;
        if (user.getRole() == Role.CLIENT) {
            KycStatusProvider provider = kycStatus.getIfAvailable();
            status = provider == null ? KYC_NOT_SUBMITTED
                    : provider.kycStatusOf(user.getId()).orElse(KYC_NOT_SUBMITTED);
        }
        return new MeResponse(user.getId(), user.getEmail(), user.getPhone(), user.getDisplayName(), user.getRole(),
                status);
    }
}
