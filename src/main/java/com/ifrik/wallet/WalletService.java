package com.ifrik.wallet;

import com.ifrik.ledger.UvOperationView;
import com.ifrik.shared.Actor;
import com.ifrik.shared.PageResponse;
import java.util.UUID;
import org.springframework.data.domain.Pageable;

/** Un portefeuille est national : les envois entre pays passent par un transfert IFRIK. */
public interface WalletService {

    // Client

    /** Ouvre le portefeuille ; exige un KYC validé. */
    WalletView activate(Actor client, String pin);

    WalletView mine(Actor client);

    /** {@code currentPin} n'est pas demandé après une réinitialisation par IFRIK. */
    WalletView changePin(Actor client, String currentPin, String newPin);

    PageResponse<UvOperationView> myOperations(Actor client, Pageable pageable);

    PaymentQuote quoteTransfer(Actor client, String phone, Long amountXaf);

    WalletView transfer(Actor client, String phone, Long amountXaf, String pin, String idempotencyKey);

    PaymentQuote quotePayment(Actor client, String merchantCode, Long amountXaf);

    /** {@code reference} : numéro de facture ou de commande. */
    WalletView pay(Actor client, String merchantCode, Long amountXaf, String reference, String pin,
            String idempotencyKey);

    /** Règle montant et frais d'un transfert IFRIK en attente de dépôt. */
    WalletView payIfrikTransfer(Actor client, UUID transferId, Long version, String pin);

    PageResponse<WithdrawalView> myWithdrawals(Actor client, Pageable pageable);

    WithdrawalView confirmWithdrawal(Actor client, UUID withdrawalId, Long version, String pin);

    WithdrawalView refuseWithdrawal(Actor client, UUID withdrawalId, Long version);

    // Agent

    /** Nom du titulaire, à vérifier avant un dépôt. */
    String holderName(Actor agent, String phone);

    /** Espèces reçues : le portefeuille est crédité, les UV de l'agent débités. */
    void deposit(Actor agent, String phone, Long amountXaf, String idempotencyKey);

    /** Propose un retrait, que le client confirme avec son code PIN. */
    WithdrawalView requestWithdrawal(Actor agent, String phone, Long amountXaf);

    PageResponse<WithdrawalView> deskWithdrawals(Actor agent, Pageable pageable);

    // IFRIK

    WalletView get(UUID userId);

    PageResponse<UvOperationView> operations(UUID userId, Pageable pageable);

    WalletView setStatus(UUID userId, WalletStatus status, Long version);

    WalletView resetPin(UUID userId);

    PageResponse<MerchantView> merchants(Pageable pageable);

    /** Le propriétaire est désigné par le téléphone de son portefeuille. */
    MerchantView createMerchant(String name, String ownerPhone);

    MerchantView setMerchantActive(UUID merchantId, boolean active, Long version);
}
