package com.ifrik.agency;

import com.ifrik.ledger.UvOperationView;
import com.ifrik.shared.Actor;
import com.ifrik.shared.PageResponse;
import com.ifrik.transfer.AgencyTransferView;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Pageable;

/**
 * Réseau de distribution. IFRIK gère les super partenaires ; chaque super partenaire gère seul ses agents et ne voit
 * que les siens (sinon 404). Avec une clé d'idempotence, rejouer la même demande ne redéplace rien.
 */
public interface AgencyService {

    // Super partenaire ou agent connecté

    AgencyView mine(Actor actor);

    AgencyView setLowBalanceThreshold(Actor actor, Long thresholdXaf, Long version);

    PageResponse<UvOperationView> myOperations(Actor actor, Pageable pageable);

    PageResponse<UvOperationView> myCommissions(Actor actor, Pageable pageable);

    /** Convertit des commissions gagnées en UV utilisables. */
    AgencyView payOutCommissions(Actor actor, Long amountXaf, String idempotencyKey);

    UvRequestView requestUv(Actor actor, Long amountXaf, String paymentReference);

    PageResponse<UvRequestView> myRequests(Actor actor, Pageable pageable);

    /** Rend des UV au niveau supérieur (super partenaire ou IFRIK), contre des espèces remises hors application. */
    AgencyView returnUv(Actor actor, Long amountXaf, String idempotencyKey);

    // Super partenaire

    AgencyView createAgent(Actor actor, NewAgency agent);

    List<AgencyView> myAgents(Actor actor);

    AgencyView myAgent(Actor actor, UUID agentId);

    AgencyView setAgentStatus(Actor actor, UUID agentId, AgencyStatus status, Long version);

    PageResponse<UvOperationView> agentOperations(Actor actor, UUID agentId, Pageable pageable);

    /** Donne des UV à un de ses agents ; renvoie l'agence du super partenaire. */
    AgencyView supply(Actor actor, UUID agentId, Long amountXaf, String paymentReference, String idempotencyKey);

    PageResponse<UvRequestView> agentRequests(Actor actor, UvRequestStatus status, Pageable pageable);

    // Agent : transferts IFRIK au guichet

    AgencyTransferView findTransfer(Actor actor, String reference);

    /** Réservé aux agents habilités (CASH_COLLECTION). {@code receivedXaf} : espèces réellement comptées. */
    AgencyTransferView cashIn(Actor actor, String reference, Long version, Long receivedXaf);

    AgencyTransferView cashOut(Actor actor, String reference, Long version, String pickupCode);

    // IFRIK (opérateur ou admin)

    PageResponse<AgencyView> search(AgencyType type, AgencyStatus status, UUID superPartnerId, String country,
            Pageable pageable);

    AgencyView get(UUID agencyId);

    PageResponse<UvOperationView> operations(UUID agencyId, Pageable pageable);

    AgencyView createSuperPartner(Actor actor, String country, NewAgency superPartner);

    AgencyView setSuperPartnerStatus(Actor actor, UUID superPartnerId, AgencyStatus status, Long version);

    /** Remplace les habilitations d'un super partenaire ou d'un agent (admin). */
    AgencyView setPermissions(Actor actor, UUID agencyId, Set<AgencyPermission> permissions, Long version);

    /** Vend des UV à un super partenaire, contre un versement déjà reçu et contrôlé. */
    AgencyView issue(Actor actor, UUID superPartnerId, Long amountXaf, String paymentReference, String idempotencyKey);

    PageResponse<UvRequestView> superPartnerRequests(UvRequestStatus status, Pageable pageable);

    UvPosition position();

    // IFRIK pour un super partenaire, le super partenaire pour son agent

    UvRequestView approve(Actor actor, UUID requestId, Long version);

    UvRequestView reject(Actor actor, UUID requestId, Long version, String reason);
}
