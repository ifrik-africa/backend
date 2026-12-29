package com.ifrik.transfer.internal;

import com.ifrik.collection.Quote;
import com.ifrik.identity.UserDirectory;
import com.ifrik.identity.UserSummary;
import com.ifrik.shared.ApiException;
import com.ifrik.shared.FieldIssue;
import com.ifrik.shared.PageResponse;
import com.ifrik.transfer.AgencyTransfers.Desk;
import com.ifrik.transfer.CounterRequestView;
import com.ifrik.transfer.CounterTransfers;
import com.ifrik.transfer.CreationResult;
import com.ifrik.transfer.NewTransfer;
import com.ifrik.transfer.TransferStatus;
import com.ifrik.transfer.TransferView;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class CounterTransfersImpl implements CounterTransfers {

    private final TransferServiceImpl service;
    private final TransferRepository transfers;
    private final TransferLogRepository journal;
    private final UserDirectory users;
    private final Clock clock;

    CounterTransfersImpl(TransferServiceImpl service, TransferRepository transfers, TransferLogRepository journal,
            UserDirectory users, Clock clock) {
        this.service = service;
        this.transfers = transfers;
        this.journal = journal;
        this.users = users;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public Quote quote(Desk desk, UUID clientUserId, String originCountry, String destinationCountry,
            Long amountXaf) {
        requireOwnCountry(desk, originCountry);
        return service.quoteFor(clientUserId, originCountry, destinationCountry, amountXaf);
    }

    @Override
    public CreationResult<CounterRequestView> create(Desk desk, UUID clientUserId, NewTransfer request,
            String idempotencyKey) {
        requireOwnCountry(desk, request.originCountry());
        if (request.purpose() == null || request.purpose().isBlank()) {
            throw ApiException.validation(List.of(FieldIssue.required("purpose")));
        }
        return service.createFor(new TransferServiceImpl.Author(desk.actor(), clientUserId, desk), request,
                idempotencyKey, t -> view(desk, t));
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<CounterRequestView> search(Desk desk, UUID clientUserId, List<TransferStatus> statuses,
            String query, Pageable pageable) {
        Specification<Transfer> spec = (root, q, cb) -> cb.and(cb.isNotNull(root.get("createdByAgencyId")),
                cb.or(cb.equal(root.get("createdByAgencyId"), desk.agencyId()),
                        cb.equal(root.get("collectedByAgencyId"), desk.agencyId())));
        if (clientUserId != null) {
            spec = spec.and((root, q, cb) -> cb.equal(root.get("senderUserId"), clientUserId));
        }
        if (statuses != null && !statuses.isEmpty()) {
            spec = spec.and((root, q, cb) -> root.get("status").in(statuses));
        }
        if (query != null && !query.isBlank()) {
            spec = spec.and(service.matching(query.strip()));
        }
        return PageResponse.of(transfers.findAll(spec, pageable), t -> view(desk, t));
    }

    @Override
    @Transactional(readOnly = true)
    public CounterRequestView get(Desk desk, String reference) {
        return view(desk, own(desk, transfers.findByReference(clean(reference)).orElseThrow(this::notFound)));
    }

    /** La ligne est verrouillée : deux impressions simultanées ne donnent pas deux originaux. */
    @Override
    @Transactional
    public FormPrint print(Desk desk, String reference) {
        Transfer t = own(desk, transfers.lockByReference(clean(reference)).orElseThrow(this::notFound));
        int number = prints(t) + 1;
        journal.saveAndFlush(new TransferLogEntry(t.getId(), TransferLogEntry.Type.FORM_PRINTED, null, null,
                desk.actor().userId(), number == 1 ? "Original" : "Duplicata n° " + (number - 1),
                TransferLogEntry.Visibility.INTERNAL, clock.instant()));
        return new FormPrint(view(desk, t), number);
    }

    private int prints(Transfer t) {
        return (int) journal.countByTransferIdAndType(t.getId(), TransferLogEntry.Type.FORM_PRINTED);
    }

    private static String clean(String reference) {
        return reference.strip().toUpperCase(Locale.ROOT);
    }

    private Transfer own(Desk desk, Transfer t) {
        if (t.getCreatedByAgencyId() == null || !desk.agencyId().equals(t.getCreatedByAgencyId())
                && !desk.agencyId().equals(t.getCollectedByAgencyId())) {
            throw notFound();
        }
        return t;
    }

    private ApiException notFound() {
        return ApiException.notFound("Demande introuvable dans votre agence.");
    }

    /** Le client est présent au guichet : l'argent part du pays de l'agence. */
    private static void requireOwnCountry(Desk desk, String originCountry) {
        if (originCountry == null || !originCountry.strip().equalsIgnoreCase(desk.country())) {
            throw ApiException.validation("originCountry",
                    "Votre agence ne saisit que des transferts au départ de son pays (" + desk.country() + ").");
        }
    }

    private CounterRequestView view(Desk desk, Transfer t) {
        UserSummary client = users.find(t.getSenderUserId()).orElseThrow();
        boolean handsOverCode = !client.canSignIn() && desk.agencyId().equals(t.getCollectedByAgencyId())
                && t.awaitsPickup();
        return new CounterRequestView(t.getId(), t.getReference(), client.id(), client.displayName(), client.phone(),
                t.getOriginCountry(), t.getDestinationCountry(), t.getAmountXaf(), t.getFeeXaf(), t.getTotalXaf(),
                true, t.getPurpose(),
                new TransferView.Beneficiary(t.getBeneficiaryFullName(), t.getBeneficiaryPhone(),
                        t.getBeneficiaryCountry(), t.getPayoutMethod(), new LinkedHashMap<>(t.getPayoutDetails())),
                t.getStatus(), t.getStatus().counterLabel(), t.getStatusReason(), t.getReceivedXaf(),
                handsOverCode ? t.getPickupCode() : null, prints(t), t.getCreatedAt(), t.getPaidAt(), t.getVersion());
    }
}
