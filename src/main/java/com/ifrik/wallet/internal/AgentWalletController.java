package com.ifrik.wallet.internal;

import com.ifrik.shared.Actor;
import com.ifrik.shared.PageResponse;
import com.ifrik.wallet.WalletService;
import com.ifrik.wallet.WithdrawalView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Dépôts et retraits des portefeuilles au guichet de l'agent. */
@RestController
@RequestMapping("/api/v1/agent/wallets")
@Tag(name = "Agent : dépôts et retraits des clients")
class AgentWalletController {

    private final WalletService wallets;

    AgentWalletController(WalletService wallets) {
        this.wallets = wallets;
    }

    record PhoneBody(@NotBlank @Size(max = 25) String phone) {
    }

    record CashBody(@NotBlank @Size(max = 25) String phone, @NotNull Long amountXaf) {
    }

    record HolderView(String holderName) {
    }

    record DepositReceipt(String holderName, long amountXaf) {
    }

    @PostMapping("/lookup")
    @Operation(summary = "Nom du titulaire d'un portefeuille de mon pays")
    HolderView lookup(Actor actor, @Valid @RequestBody PhoneBody body) {
        return new HolderView(wallets.holderName(actor, body.phone()));
    }

    @PostMapping("/deposits")
    @Operation(summary = "Dépôt : espèces reçues, portefeuille crédité, mes UV débités ; Idempotency-Key obligatoire")
    DepositReceipt deposit(Actor actor, @Valid @RequestBody CashBody body,
            @RequestHeader(name = "Idempotency-Key", required = false) String key) {
        wallets.deposit(actor, body.phone(), body.amountXaf(), key);
        return new DepositReceipt(wallets.holderName(actor, body.phone()), body.amountXaf());
    }

    @PostMapping("/withdrawals")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Proposer un retrait : le client le confirme, puis je remets les espèces")
    WithdrawalView withdraw(Actor actor, @Valid @RequestBody CashBody body) {
        return wallets.requestWithdrawal(actor, body.phone(), body.amountXaf());
    }

    @GetMapping("/withdrawals")
    @Operation(summary = "Retraits de mon guichet et leur statut")
    PageResponse<WithdrawalView> withdrawals(Actor actor, Pageable pageable) {
        return wallets.deskWithdrawals(actor, WalletPaging.newestFirst(pageable));
    }
}
