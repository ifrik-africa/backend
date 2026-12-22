package com.ifrik.wallet;

import java.time.Instant;
import java.util.UUID;

/** Événement à notifier à une personne ; {@code eventId} rend la notification idempotente. */
public record WalletNotice(UUID eventId, UUID recipientUserId, Kind kind, Long amountXaf, String counterparty,
        UUID withdrawalId, Instant occurredAt) {

    public enum Kind {
        DEPOSIT_RECEIVED,
        MONEY_RECEIVED,
        PAYMENT_RECEIVED,
        WITHDRAWAL_TO_CONFIRM,
        /** Pour l'agent : il peut remettre les espèces. */
        WITHDRAWAL_CONFIRMED,
        WITHDRAWAL_REFUSED,
        PIN_BLOCKED,
        PIN_RESET
    }
}
