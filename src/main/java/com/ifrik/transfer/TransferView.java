package com.ifrik.transfer;

import com.ifrik.collection.PayoutMethod;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Détail d'un transfert. Côté client, le journal ne contient que les entrées visibles du client et l'auteur est
 * montré comme YOU ou IFRIK. {@code pickupCode} est le code
 * secret à donner au bénéficiaire d'un retrait en espèces. Côté opérateur : en plus le client, les notes internes et l'auteur réel.
 */
public record TransferView(
        UUID id,
        String reference,
        String originCountry,
        String destinationCountry,
        long amountXaf,
        int feeRateBp,
        long feeXaf,
        long totalXaf,
        boolean feesIndicative,
        String purpose,
        Channel channel,
        Long receivedXaf,
        TransferStatus status,
        String statusReason,
        boolean refundRequired,
        String refundNotice,
        Beneficiary beneficiary,
        String pickupCode,
        List<DepositProofView> depositProofs,
        List<TimelineEntry> timeline,
        boolean receiptAvailable,
        Instant paidAt,
        Instant createdAt,
        Instant updatedAt,
        Long version,
        Sender sender,
        List<String> availableActions) {

    /** Demande faite en ligne par le client, ou saisie au guichet d'une agence. */
    public enum Channel {
        ONLINE,
        COUNTER
    }

    public static final String REFUND_NOTICE = "Remboursement à prévoir (simulé).";

    public record Beneficiary(String fullName, String phone, String country, PayoutMethod payoutMethod,
            Map<String, Object> payoutDetails) {
    }

    /**
     * {@code type} : CREATED, STATUS_CHANGED, PROOF_SUBMITTED, PROOF_ACCEPTED, PROOF_REFUSED, NOTE ou FORM_PRINTED.
     * {@code actor} : côté client YOU ou IFRIK ; côté back-office CLIENT, STAFF, AGENCY ou SYSTEM. {@code actorUserId},
     * {@code actorName} et {@code visibility} (CLIENT ou INTERNAL) ne sont remplis que pour le back-office.
     */
    public record TimelineEntry(long id, String type, TransferStatus fromStatus, TransferStatus toStatus,
            String message, String actor, UUID actorUserId, String actorName, String visibility, Instant createdAt) {
    }

    /** Rempli pour le back-office seulement. */
    public record Sender(UUID userId, String displayName, String email, String phone, String kycStatus) {
    }
}
