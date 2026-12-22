package com.ifrik.ledger.internal;

import com.ifrik.ledger.TariffUpdate;
import com.ifrik.ledger.TariffView;
import com.ifrik.ledger.Tariffs;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Barème : frais, taxes, commissions, limites")
class TariffController {

    private final Tariffs tariffs;

    TariffController(Tariffs tariffs) {
        this.tariffs = tariffs;
    }

    @GetMapping("/backoffice/uv-tariffs")
    @Operation(summary = "Barème de chaque opération, par pays")
    List<TariffView> all() {
        return tariffs.all();
    }

    @PutMapping("/admin/uv-tariffs/{id}")
    @Operation(summary = "Changer un barème (admin)")
    TariffView update(@PathVariable UUID id, @Valid @RequestBody TariffUpdate body) {
        return tariffs.update(id, body);
    }
}
