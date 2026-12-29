package com.ifrik.counter.internal;

import com.ifrik.agency.AgentDesk;
import com.ifrik.collection.CollectionCatalog;
import com.ifrik.collection.CountryView;
import com.ifrik.collection.Quote;
import com.ifrik.identity.UserDirectory;
import com.ifrik.identity.UserSummary;
import com.ifrik.kyc.CounterKyc;
import com.ifrik.kyc.KycFileView;
import com.ifrik.shared.Actor;
import com.ifrik.shared.PageResponse;
import com.ifrik.transfer.AgencyTransfers;
import com.ifrik.transfer.CounterRequestView;
import com.ifrik.transfer.CounterTransfers;
import com.ifrik.transfer.CreationResult;
import com.ifrik.transfer.NewTransfer;
import com.ifrik.transfer.TransferStatus;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Demandes de transfert du guichet : devis, enregistrement, recherche et impression. */
@Service
class CounterRequests {

    record Printed(byte[] pdf, String fileName) {
    }

    private final AgentDesk desks;
    private final CounterClients clients;
    private final CounterTransfers transfers;
    private final CounterKyc kyc;
    private final UserDirectory users;
    private final CollectionCatalog catalog;
    private final Clock clock;

    CounterRequests(AgentDesk desks, CounterClients clients, CounterTransfers transfers, CounterKyc kyc,
            UserDirectory users, CollectionCatalog catalog, Clock clock) {
        this.desks = desks;
        this.clients = clients;
        this.transfers = transfers;
        this.kyc = kyc;
        this.users = users;
        this.catalog = catalog;
        this.clock = clock;
    }

    Quote quote(Actor actor, UUID clientId, String originCountry, String destinationCountry, Long amountXaf) {
        AgencyTransfers.Desk desk = desk(actor);
        return transfers.quote(desk, clients.active(clientId).id(), originCountry, destinationCountry, amountXaf);
    }

    CreationResult<CounterRequestView> create(Actor actor, UUID clientId, NewTransfer request, String key) {
        AgencyTransfers.Desk desk = desk(actor);
        return transfers.create(desk, clients.active(clientId).id(), request, key);
    }

    PageResponse<CounterRequestView> search(Actor actor, UUID clientId, List<TransferStatus> statuses, String query,
            Pageable pageable) {
        return transfers.search(desk(actor), clientId, statuses, query, pageable);
    }

    CounterRequestView get(Actor actor, String reference) {
        return transfers.get(desk(actor), reference);
    }

    /** Une seule transaction : si le PDF échoue, l'impression n'est pas comptée. */
    @Transactional
    public Printed print(Actor actor, String reference) {
        AgencyTransfers.Desk desk = desk(actor);
        CounterTransfers.FormPrint print = transfers.print(desk, reference);
        CounterRequestView request = print.request();
        KycFileView identity = kyc.find(request.clientId());
        String agent = users.find(actor.userId()).map(UserSummary::displayName).orElse("");
        byte[] pdf = RequestForm.render(new RequestForm.Content(request, print.number(), desk.label(), agent,
                clock.instant(), countryName(identity.residenceCountry()), identity.idType(), identity.idNumber(),
                identity.idExpiryDate(), countryName(request.originCountry()),
                countryName(request.destinationCountry())));
        return new Printed(pdf, "demande-" + request.reference() + (print.duplicate() ? "-duplicata" : "") + ".pdf");
    }

    private AgencyTransfers.Desk desk(Actor actor) {
        AgentDesk.Desk desk = desks.mine(actor);
        return new AgencyTransfers.Desk(actor, desk.agencyId(), desk.country(), desk.name());
    }

    private String countryName(String code) {
        return code == null ? "" : catalog.country(code).map(CountryView::name).orElse(code);
    }
}
