package com.ifrik.wallet.internal;

import com.ifrik.ledger.UvOperationView;
import com.ifrik.shared.Actor;
import com.ifrik.shared.PageResponse;
import com.ifrik.shared.web.VersionRequest;
import com.ifrik.wallet.PaymentQuote;
import com.ifrik.wallet.WalletService;
import com.ifrik.wallet.WalletView;
import com.ifrik.wallet.WithdrawalView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Portefeuille du client connecté. Les numéros de téléphone passent dans le corps, jamais dans l'URL. */
@RestController
@RequestMapping("/api/v1/wallet")
@Tag(name = "Portefeuille (client)")
class WalletController {

    private final WalletService wallets;

    WalletController(WalletService wallets) {
        this.wallets = wallets;
    }

    record PinBody(@NotNull String pin) {
        @Override
        public String toString() {
            return "PinBody[***]";
        }
    }

    record ChangePinBody(String currentPin, @NotNull String newPin) {
        @Override
        public String toString() {
            return "ChangePinBody[***]";
        }
    }

    record TransferQuoteBody(@NotBlank @Size(max = 25) String phone, @NotNull Long amountXaf) {
    }

    record TransferBody(@NotBlank @Size(max = 25) String phone, @NotNull Long amountXaf, @NotNull String pin) {
        @Override
        public String toString() {
            return "TransferBody[***]";
        }
    }

    record PaymentQuoteBody(@NotBlank @Size(max = 10) String merchantCode, @NotNull Long amountXaf) {
    }

    record PaymentBody(@NotBlank @Size(max = 10) String merchantCode, @NotNull Long amountXaf,
            @Size(max = 80) String reference, @NotNull String pin) {
        @Override
        public String toString() {
            return "PaymentBody[***]";
        }
    }

    record ConfirmBody(@NotNull Long version, @NotNull String pin) {
        @Override
        public String toString() {
            return "ConfirmBody[***]";
        }
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Ouvrir mon portefeuille et choisir un code PIN à 5 chiffres (KYC validé obligatoire)")
    WalletView activate(Actor actor, @Valid @RequestBody PinBody body) {
        return wallets.activate(actor, body.pin());
    }

    @GetMapping
    @Operation(summary = "Mon portefeuille et son solde")
    WalletView mine(Actor actor) {
        return wallets.mine(actor);
    }

    @PutMapping("/pin")
    @Operation(summary = "Changer mon code PIN, ou en choisir un après une réinitialisation")
    WalletView changePin(Actor actor, @Valid @RequestBody ChangePinBody body) {
        return wallets.changePin(actor, body.currentPin(), body.newPin());
    }

    @GetMapping("/operations")
    @Operation(summary = "Mon relevé, du plus récent au plus ancien")
    PageResponse<UvOperationView> operations(Actor actor, Pageable pageable) {
        return wallets.myOperations(actor, WalletPaging.unsorted(pageable));
    }

    @PostMapping("/transfers/quote")
    @Operation(summary = "Nom du destinataire et coût d'un envoi, avant de confirmer")
    PaymentQuote quoteTransfer(Actor actor, @Valid @RequestBody TransferQuoteBody body) {
        return wallets.quoteTransfer(actor, body.phone(), body.amountXaf());
    }

    @PostMapping("/transfers")
    @Operation(summary = "Envoyer de l'argent à un autre portefeuille du même pays ; Idempotency-Key obligatoire")
    WalletView transfer(Actor actor, @Valid @RequestBody TransferBody body,
            @RequestHeader(name = "Idempotency-Key", required = false) String key) {
        return wallets.transfer(actor, body.phone(), body.amountXaf(), body.pin(), key);
    }

    @PostMapping("/payments/quote")
    @Operation(summary = "Nom du marchand et coût d'un paiement, avant de confirmer")
    PaymentQuote quotePayment(Actor actor, @Valid @RequestBody PaymentQuoteBody body) {
        return wallets.quotePayment(actor, body.merchantCode(), body.amountXaf());
    }

    @PostMapping("/payments")
    @Operation(summary = "Payer un marchand ou une facture par code marchand ; Idempotency-Key obligatoire")
    WalletView pay(Actor actor, @Valid @RequestBody PaymentBody body,
            @RequestHeader(name = "Idempotency-Key", required = false) String key) {
        return wallets.pay(actor, body.merchantCode(), body.amountXaf(), body.reference(), body.pin(), key);
    }

    @PostMapping("/ifrik-transfers/{transferId}/pay")
    @Operation(summary = "Payer un transfert IFRIK (montant et frais) depuis mon portefeuille")
    WalletView payIfrikTransfer(Actor actor, @PathVariable UUID transferId, @Valid @RequestBody ConfirmBody body) {
        return wallets.payIfrikTransfer(actor, transferId, body.version(), body.pin());
    }

    @GetMapping("/withdrawals")
    @Operation(summary = "Mes retraits, dont ceux à confirmer")
    PageResponse<WithdrawalView> withdrawals(Actor actor, Pageable pageable) {
        return wallets.myWithdrawals(actor, WalletPaging.newestFirst(pageable));
    }

    @PostMapping("/withdrawals/{id}/confirm")
    @Operation(summary = "Confirmer un retrait avec mon code PIN : le portefeuille est débité")
    WithdrawalView confirm(Actor actor, @PathVariable UUID id, @Valid @RequestBody ConfirmBody body) {
        return wallets.confirmWithdrawal(actor, id, body.version(), body.pin());
    }

    @PostMapping("/withdrawals/{id}/refuse")
    @Operation(summary = "Refuser un retrait")
    WithdrawalView refuse(Actor actor, @PathVariable UUID id, @Valid @RequestBody VersionRequest body) {
        return wallets.refuseWithdrawal(actor, id, body.version());
    }
}
