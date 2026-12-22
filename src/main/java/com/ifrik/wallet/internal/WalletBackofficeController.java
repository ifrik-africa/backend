package com.ifrik.wallet.internal;

import com.ifrik.ledger.UvOperationView;
import com.ifrik.shared.PageResponse;
import com.ifrik.shared.Pagination;
import com.ifrik.wallet.MerchantView;
import com.ifrik.wallet.WalletService;
import com.ifrik.wallet.WalletStatus;
import com.ifrik.wallet.WalletView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Service client IFRIK : portefeuilles (opérateur) et marchands (création par l'admin). */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "Back-office : portefeuilles et marchands")
class WalletBackofficeController {

    private final WalletService wallets;

    WalletBackofficeController(WalletService wallets) {
        this.wallets = wallets;
    }

    record StatusBody(@NotNull WalletStatus status, @NotNull Long version) {
    }

    record NewMerchant(@NotBlank @Size(max = 150) String name, @NotBlank @Size(max = 25) String ownerPhone) {
    }

    record ActiveBody(@NotNull Boolean active, @NotNull Long version) {
    }

    @GetMapping("/backoffice/wallets/{userId}")
    @Operation(summary = "Portefeuille d'un client")
    WalletView get(@PathVariable UUID userId) {
        return wallets.get(userId);
    }

    @GetMapping("/backoffice/wallets/{userId}/operations")
    @Operation(summary = "Relevé d'un client")
    PageResponse<UvOperationView> operations(@PathVariable UUID userId, Pageable pageable) {
        return wallets.operations(userId, WalletPaging.unsorted(pageable));
    }

    @PatchMapping("/backoffice/wallets/{userId}")
    @Operation(summary = "Suspendre (perte du téléphone, fraude) ou réactiver un portefeuille")
    WalletView setStatus(@PathVariable UUID userId, @Valid @RequestBody StatusBody body) {
        return wallets.setStatus(userId, body.status(), body.version());
    }

    @PostMapping("/backoffice/wallets/{userId}/reset-pin")
    @Operation(summary = "Réinitialiser le code PIN après contrôle d'identité ; le client en choisit un nouveau")
    WalletView resetPin(@PathVariable UUID userId) {
        return wallets.resetPin(userId);
    }

    @GetMapping("/backoffice/merchants")
    @Operation(summary = "Marchands")
    PageResponse<MerchantView> merchants(Pageable pageable) {
        return wallets.merchants(Pagination.sanitize(pageable, Set.of("code", "name"), Sort.by("code")));
    }

    @PostMapping("/admin/merchants")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Créer un marchand, payé sur le portefeuille de son propriétaire")
    MerchantView createMerchant(@Valid @RequestBody NewMerchant body) {
        return wallets.createMerchant(body.name(), body.ownerPhone());
    }

    @PatchMapping("/admin/merchants/{id}")
    @Operation(summary = "Activer ou désactiver un marchand")
    MerchantView setActive(@PathVariable UUID id, @Valid @RequestBody ActiveBody body) {
        return wallets.setMerchantActive(id, body.active(), body.version());
    }
}
