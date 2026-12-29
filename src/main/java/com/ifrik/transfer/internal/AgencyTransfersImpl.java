package com.ifrik.transfer.internal;

import com.ifrik.collection.PayoutMethod;
import com.ifrik.shared.Actor;
import com.ifrik.shared.ApiException;
import com.ifrik.shared.ErrorCode;
import com.ifrik.shared.Role;
import com.ifrik.shared.Versions;
import com.ifrik.transfer.AgencyTransferView;
import com.ifrik.transfer.AgencyTransferView.Operation;
import com.ifrik.transfer.AgencyTransfers;
import com.ifrik.transfer.TransferEvents;
import com.ifrik.transfer.TransferStatus;
import com.ifrik.transfer.WalletTransfers;
import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class AgencyTransfersImpl implements AgencyTransfers, WalletTransfers {

    static final int MAX_PICKUP_ATTEMPTS = 5;

    private final TransferRepository transfers;
    private final TransferLogRepository journal;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    AgencyTransfersImpl(TransferRepository transfers, TransferLogRepository journal, ApplicationEventPublisher events,
            Clock clock) {
        this.transfers = transfers;
        this.journal = journal;
        this.events = events;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public AgencyTransferView find(Desk desk, String reference) {
        Transfer t = load(reference);
        Operation operation = operationFor(desk, t);
        if (operation == null) {
            throw notFound();
        }
        return view(t, operation);
    }

    @Override
    @Transactional
    public AgencyTransferView cashIn(Desk desk, String reference, Long version, Long receivedXaf) {
        Transfer t = load(reference);
        if (!t.getOriginCountry().equals(desk.country())) {
            throw notFound();
        }
        Versions.check(version, t.getVersion());
        TransferTransitions.next(t.getStatus(), TransferAction.AGENCY_CASH_IN, desk.actor().role());
        if (receivedXaf == null || receivedXaf != t.getTotalXaf()) {
            throw new ApiException(ErrorCode.RECEIVED_AMOUNT_MISMATCH,
                    "Le montant reçu doit être exactement " + t.getTotalXaf() + " XAF, frais compris.")
                    .with("expectedXaf", t.getTotalXaf());
        }
        t.markCollected(desk.agencyId(), receivedXaf);
        Instant now = move(desk.actor(), t, version, TransferAction.AGENCY_CASH_IN,
                "Dépôt en espèces à l'agence " + desk.label() + " : " + receivedXaf + " XAF reçus");
        events.publishEvent(new TransferEvents.DepositConfirmed(UUID.randomUUID(), t.getId(), t.getReference(),
                t.getSenderUserId(), now));
        return view(t, Operation.CASH_IN);
    }

    @Override
    @Transactional(noRollbackFor = ApiException.class)
    public void checkPickupCode(Desk desk, String reference, String code) {
        Transfer t = load(reference);
        if (operationFor(desk, t) != Operation.CASH_OUT) {
            throw notFound();
        }
        // L'essai est compté avant la comparaison : des requêtes simultanées ne donnent pas d'essais en plus.
        if (transfers.countPickupAttempt(t.getId(), MAX_PICKUP_ATTEMPTS) == 0) {
            throw new ApiException(ErrorCode.PICKUP_CODE_LOCKED);
        }
        requireCode(t, code);
        transfers.resetPickupAttempts(t.getId());
    }

    @Override
    @Transactional
    public AgencyTransferView cashOut(Desk desk, String reference, Long version, String code) {
        Transfer t = load(reference);
        if (t.getPayoutMethod() != PayoutMethod.CASH_PICKUP || !t.getDestinationCountry().equals(desk.country())) {
            throw notFound();
        }
        requireCode(t, code);
        t.markPaid(clock.instant());
        Instant now = move(desk.actor(), t, version, TransferAction.AGENCY_CASH_OUT,
                "Retrait en espèces à l'agence " + desk.label());
        events.publishEvent(new TransferEvents.TransferPaid(UUID.randomUUID(), t.getId(), t.getReference(),
                t.getSenderUserId(), t.getAmountXaf(), now));
        return view(t, Operation.CASH_OUT);
    }

    @Override
    @Transactional
    public Paid pay(Actor client, UUID transferId, Long version) {
        Transfer t = transfers.findByIdAndSenderUserId(transferId, client.userId())
                .orElseThrow(() -> ApiException.notFound("Transfert introuvable."));
        Instant now = move(client, t, version, TransferAction.WALLET_PAY, "Payé depuis le portefeuille IFRIK");
        events.publishEvent(new TransferEvents.DepositConfirmed(UUID.randomUUID(), t.getId(), t.getReference(),
                t.getSenderUserId(), now));
        return new Paid(t.getId(), t.getReference(), t.getOriginCountry(), t.getTotalXaf());
    }

    private Instant move(Actor actor, Transfer t, Long version, TransferAction action, String message) {
        Versions.check(version, t.getVersion());
        TransferStatus from = t.getStatus();
        TransferStatus to = TransferTransitions.next(from, action, actor.role());
        Instant now = clock.instant();
        t.moveTo(to, null);
        transfers.saveAndFlush(t);
        journal.save(new TransferLogEntry(t.getId(), TransferLogEntry.Type.STATUS_CHANGED, from, to,
                actor.userId(), message, TransferLogEntry.Visibility.CLIENT, now));
        return now;
    }

    private static Operation operationFor(Desk desk, Transfer t) {
        Role role = desk.actor().role();
        if (t.getOriginCountry().equals(desk.country())
                && TransferTransitions.allowed(t.getStatus(), TransferAction.AGENCY_CASH_IN, role)) {
            return Operation.CASH_IN;
        }
        if (t.getDestinationCountry().equals(desk.country()) && t.getPayoutMethod() == PayoutMethod.CASH_PICKUP
                && TransferTransitions.allowed(t.getStatus(), TransferAction.AGENCY_CASH_OUT, role)) {
            return Operation.CASH_OUT;
        }
        return null;
    }

    private static AgencyTransferView view(Transfer t, Operation operation) {
        boolean payout = operation == Operation.CASH_OUT;
        return new AgencyTransferView(t.getId(), t.getReference(), t.getStatus(), operation,
                payout ? t.getAmountXaf() : t.getTotalXaf(), payout ? t.getBeneficiaryFullName() : null,
                t.getVersion());
    }

    private static void requireCode(Transfer t, String code) {
        if (t.getPickupCode() == null || code == null || !t.getPickupCode().equals(code.strip())) {
            throw new ApiException(ErrorCode.INVALID_PICKUP_CODE);
        }
    }

    private Transfer load(String reference) {
        return transfers.findByReference(reference.strip().toUpperCase(Locale.ROOT))
                .orElseThrow(AgencyTransfersImpl::notFound);
    }

    private static ApiException notFound() {
        return ApiException.notFound("Aucun dépôt ni retrait à traiter dans votre agence pour cette référence.");
    }
}
