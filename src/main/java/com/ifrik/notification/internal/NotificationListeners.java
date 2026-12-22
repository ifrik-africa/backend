package com.ifrik.notification.internal;

import com.ifrik.agency.UvEvents;
import com.ifrik.kyc.KycEvents;
import com.ifrik.notification.NotificationType;
import com.ifrik.transfer.TransferEvents;
import com.ifrik.wallet.WalletNotice;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

/**
 * Écouteurs des événements métier (ADR 0002, « Événements et notifications »). Chaque écouteur s'exécute après la
 * validation de la transaction qui a publié l'événement, de façon asynchrone ; le registre d'événements le rejoue en
 * cas d'échec ou de redémarrage, et l'insertion sans doublon garantit une seule notification par événement.
 * Pas de notification pour KycSubmitted, TransferCreated, DepositProofSubmitted, ni pour une annulation par le client.
 */
@Component
class NotificationListeners {

    private final NotificationService notifications;

    NotificationListeners(NotificationService notifications) {
        this.notifications = notifications;
    }

    @ApplicationModuleListener
    void on(KycEvents.KycValidated e) {
        notifications.notify(e.eventId(), e.userId(), NotificationType.KYC_VALIDATED, params("kycFileId", e.kycFileId()));
    }

    @ApplicationModuleListener
    void on(KycEvents.KycComplementRequested e) {
        notifications.notify(e.eventId(), e.userId(), NotificationType.KYC_COMPLEMENT_REQUESTED,
                params("kycFileId", e.kycFileId(), "reason", e.reason()));
    }

    @ApplicationModuleListener
    void on(KycEvents.KycRejected e) {
        notifications.notify(e.eventId(), e.userId(), NotificationType.KYC_REJECTED,
                params("kycFileId", e.kycFileId(), "reason", e.reason()));
    }

    @ApplicationModuleListener
    void on(TransferEvents.DepositProofRefused e) {
        notifications.notify(e.eventId(), e.senderUserId(), NotificationType.DEPOSIT_PROOF_REFUSED,
                params("transferId", e.transferId(), "reference", e.reference(), "reason", e.reason()));
    }

    @ApplicationModuleListener
    void on(TransferEvents.DepositConfirmed e) {
        notifications.notify(e.eventId(), e.senderUserId(), NotificationType.DEPOSIT_CONFIRMED,
                params("transferId", e.transferId(), "reference", e.reference()));
    }

    @ApplicationModuleListener
    void on(TransferEvents.TransferProcessing e) {
        notifications.notify(e.eventId(), e.senderUserId(), NotificationType.TRANSFER_PROCESSING,
                params("transferId", e.transferId(), "reference", e.reference()));
    }

    @ApplicationModuleListener
    void on(TransferEvents.TransferPaid e) {
        notifications.notify(e.eventId(), e.senderUserId(), NotificationType.TRANSFER_PAID,
                params("transferId", e.transferId(), "reference", e.reference(), "amountXaf", e.amountXaf()));
    }

    @ApplicationModuleListener
    void on(TransferEvents.TransferCancelled e) {
        if (!e.byOperator()) {
            return;
        }
        notifications.notify(e.eventId(), e.senderUserId(), NotificationType.TRANSFER_CANCELLED,
                params("transferId", e.transferId(), "reference", e.reference(), "reason", e.reason(),
                        "refundRequired", e.refundRequired()));
    }

    @ApplicationModuleListener
    void on(TransferEvents.TransferRejected e) {
        notifications.notify(e.eventId(), e.senderUserId(), NotificationType.TRANSFER_REJECTED,
                params("transferId", e.transferId(), "reference", e.reference(), "reason", e.reason(),
                        "refundRequired", e.refundRequired()));
    }

    @ApplicationModuleListener
    void on(UvEvents.UvRequestDecided e) {
        notifications.notify(e.eventId(), e.managerUserId(),
                e.approved() ? NotificationType.UV_REQUEST_APPROVED : NotificationType.UV_REQUEST_REJECTED,
                params("uvRequestId", e.requestId(), "amountXaf", e.amountXaf(), "reason", e.reason()));
    }

    @ApplicationModuleListener
    void on(UvEvents.UvReceived e) {
        notifications.notify(e.eventId(), e.managerUserId(), NotificationType.UV_RECEIVED,
                params("amountXaf", e.amountXaf()));
    }

    @ApplicationModuleListener
    void on(UvEvents.UvBalanceLow e) {
        notifications.notify(e.eventId(), e.recipientUserId(), NotificationType.UV_BALANCE_LOW,
                params("agencyCode", e.agencyCode(), "balanceXaf", e.balanceXaf()));
    }

    @ApplicationModuleListener
    void on(WalletNotice e) {
        notifications.notify(e.eventId(), e.recipientUserId(), NotificationType.valueOf("WALLET_" + e.kind()),
                params("amountXaf", e.amountXaf(), "counterparty", e.counterparty(), "withdrawalId",
                        e.withdrawalId()));
    }

    /** Paires clé, valeur ; les valeurs nulles sont omises et les UUID écrits en texte. */
    private static Map<String, Object> params(Object... keyValues) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < keyValues.length; i += 2) {
            Object value = keyValues[i + 1];
            if (value != null) {
                map.put((String) keyValues[i], value instanceof UUID ? value.toString() : value);
            }
        }
        return map;
    }
}
