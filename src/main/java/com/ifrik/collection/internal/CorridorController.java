package com.ifrik.collection.internal;

import com.ifrik.collection.CollectionCatalog;
import com.ifrik.collection.CorridorView;
import com.ifrik.collection.CountryView;
import com.ifrik.collection.PayoutMethodView;
import com.ifrik.shared.ApiException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Référentiels")
class CorridorController {

    private final CollectionCatalog catalog;

    CorridorController(CollectionCatalog catalog) {
        this.catalog = catalog;
    }

    @GetMapping("/countries")
    @Operation(summary = "Pays ouverts")
    List<CountryView> countries() {
        return catalog.countries();
    }

    @GetMapping("/corridors")
    @Operation(summary = "Sens de transfert (corridors) et taux de frais indicatif")
    List<CorridorView> corridors() {
        return catalog.corridors();
    }

    @GetMapping("/corridors/{id}/payout-methods")
    @Operation(summary = "Modes de réception du pays de destination, avec les champs attendus")
    List<PayoutMethodView> payoutMethods(@PathVariable UUID id) {
        CorridorView corridor = catalog.corridor(id).orElseThrow(() -> ApiException.notFound("Corridor introuvable."));
        return catalog.payoutMethods(corridor.destinationCountry());
    }
}
