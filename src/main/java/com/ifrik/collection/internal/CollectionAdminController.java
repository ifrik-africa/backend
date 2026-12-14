package com.ifrik.collection.internal;

import com.ifrik.collection.Availability;
import com.ifrik.collection.CollectionAdmin;
import com.ifrik.collection.CollectionChannel;
import com.ifrik.collection.CollectionPointCommand;
import com.ifrik.collection.CollectionPointView;
import com.ifrik.collection.CorridorView;
import com.ifrik.collection.MobileOperator;
import com.ifrik.collection.PayoutMethodView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Paramétrage des référentiels par l'admin (B05, ADM-02, ADM-03 ; ADR 0002 AC-14). */
@RestController
@RequestMapping("/api/v1/admin")
@Tag(name = "Admin : référentiels")
class CollectionAdminController {

    private final CollectionAdmin admin;

    CollectionAdminController(CollectionAdmin admin) {
        this.admin = admin;
    }

    record CorridorUpdateRequest(@Min(0) @Max(10_000) Integer feeRateBp, Boolean active, @NotNull Long version) {
    }

    record CollectionPointRequest(@NotBlank @Size(min = 2, max = 2) String country, @NotNull CollectionChannel channel,
            @NotBlank @Size(max = 150) String label, Map<String, Object> details, @NotNull Availability availability,
            Integer displayOrder, Long version) {

        CollectionPointCommand toCommand() {
            return new CollectionPointCommand(country, channel, label, details, availability, displayOrder);
        }
    }

    record PayoutOptionUpdateRequest(Availability availability, List<@Valid MobileOperator> operators,
            @NotNull Long version) {
    }

    @PutMapping("/corridors/{id}")
    @Operation(summary = "Modifier le taux fictif ou activer et désactiver un corridor")
    CorridorView updateCorridor(@PathVariable UUID id, @Valid @RequestBody CorridorUpdateRequest request) {
        return admin.updateCorridor(id, request.feeRateBp(), request.active(), request.version());
    }

    @GetMapping("/collection-points")
    @Operation(summary = "Points et comptes de collecte fictifs")
    List<CollectionPointView> collectionPoints(@RequestParam(required = false) String country) {
        return admin.collectionPoints(country);
    }

    @PostMapping("/collection-points")
    @Operation(summary = "Créer un point ou compte de collecte fictif")
    ResponseEntity<CollectionPointView> createCollectionPoint(@Valid @RequestBody CollectionPointRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(admin.createCollectionPoint(request.toCommand()));
    }

    @PutMapping("/collection-points/{id}")
    @Operation(summary = "Modifier un point ou compte de collecte fictif")
    CollectionPointView updateCollectionPoint(@PathVariable UUID id, @Valid @RequestBody CollectionPointRequest request) {
        return admin.updateCollectionPoint(id, request.toCommand(), request.version());
    }

    @GetMapping("/payout-options")
    @Operation(summary = "Modes de réception par pays")
    List<PayoutMethodView> payoutOptions() {
        return admin.payoutOptions();
    }

    @PutMapping("/payout-options/{id}")
    @Operation(summary = "Régler la disponibilité d'un mode de réception et les opérateurs Mobile Money")
    PayoutMethodView updatePayoutOption(@PathVariable UUID id, @Valid @RequestBody PayoutOptionUpdateRequest request) {
        return admin.updatePayoutOption(id, request.availability(), request.operators(), request.version());
    }
}
