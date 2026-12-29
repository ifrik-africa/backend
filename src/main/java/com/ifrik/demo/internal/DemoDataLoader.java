package com.ifrik.demo.internal;

import com.ifrik.agency.AgencyPermission;
import com.ifrik.agency.AgencyService;
import com.ifrik.agency.AgencyView;
import com.ifrik.agency.NewAgency;
import com.ifrik.agency.UvRequestView;
import com.ifrik.collection.Availability;
import com.ifrik.collection.CollectionAdmin;
import com.ifrik.collection.CollectionChannel;
import com.ifrik.collection.CollectionPointCommand;
import com.ifrik.collection.CollectionPointView;
import com.ifrik.collection.MobileOperator;
import com.ifrik.collection.PayoutMethod;
import com.ifrik.collection.PayoutMethodView;
import com.ifrik.collection.Quote;
import com.ifrik.identity.NewUser;
import com.ifrik.identity.UserDirectory;
import com.ifrik.identity.UserSummary;
import com.ifrik.kyc.KycDraft;
import com.ifrik.kyc.KycFileView;
import com.ifrik.kyc.KycService;
import com.ifrik.kyc.KycSide;
import com.ifrik.shared.Actor;
import com.ifrik.shared.BusinessTime;
import com.ifrik.shared.Role;
import com.ifrik.transfer.DepositProofCommand;
import com.ifrik.transfer.NewTransfer;
import com.ifrik.transfer.TransferService;
import com.ifrik.transfer.TransferView;
import com.ifrik.wallet.WalletService;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Jeu de démonstration (ADR 0002, « Jeu de démo »), chargé par les API publiques des modules : jamais d'écriture
 * directe dans leurs tables. Au démarrage, il n'est chargé que s'il est absent (compte opérateur de démo inexistant).
 */
@Component
@Profile("demo")
class DemoDataLoader {

    static final String AMINA_EMAIL = "amina.d@demo.ifrik.test";
    static final String JEAN_EMAIL = "jean.m@demo.ifrik.test";
    static final String OPERATOR_EMAIL = "operateur@demo.ifrik.test";
    static final String ADMIN_EMAIL = "admin@demo.ifrik.test";

    static final String MARIE_EMAIL = "marie.k@demo.ifrik.test";
    static final String PARTNER_TD_EMAIL = "partenaire.ndjamena@demo.ifrik.test";
    static final String AGENT_TD_EMAIL = "agent.moundou@demo.ifrik.test";
    static final String PARTNER_CM_EMAIL = "partenaire.douala@demo.ifrik.test";
    static final String AGENT_CM_EMAIL = "agent.yaounde@demo.ifrik.test";

    private static final Logger log = LoggerFactory.getLogger(DemoDataLoader.class);

    private final DemoProperties properties;
    private final UserDirectory users;
    private final CollectionAdmin collection;
    private final KycService kyc;
    private final TransferService transfers;
    private final AgencyService agencies;
    private final WalletService wallets;
    private final Clock clock;
    private final TransactionTemplate tx;

    DemoDataLoader(DemoProperties properties, UserDirectory users, CollectionAdmin collection, KycService kyc,
            TransferService transfers, AgencyService agencies, WalletService wallets,
            Clock clock, PlatformTransactionManager transactionManager) {
        this.properties = properties;
        this.users = users;
        this.collection = collection;
        this.kyc = kyc;
        this.transfers = transfers;
        this.agencies = agencies;
        this.wallets = wallets;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
    }

    @EventListener(ApplicationReadyEvent.class)
    void loadIfAbsent() {
        if (users.findByEmail(OPERATOR_EMAIL).isPresent()) {
            log.info("Jeu de démonstration déjà présent : rien à charger.");
            return;
        }
        tx.executeWithoutResult(status -> load());
        log.info("Jeu de démonstration chargé.");
    }

    /** Charge tout le jeu. À appeler dans une transaction (celle de la remise à zéro, ou celle du démarrage). */
    void load() {
        Map<String, CollectionPointView> banks = loadCollection();

        UserSummary amina = users.createUser(new NewUser(AMINA_EMAIL, "+23566000001", "Amina D.",
                properties.clientPassword(), Role.CLIENT, null));
        UserSummary jean = users.createUser(new NewUser(JEAN_EMAIL, "+237690000001", "Jean M.",
                properties.clientPassword(), Role.CLIENT, null));
        UserSummary marie = users.createUser(new NewUser(MARIE_EMAIL, "+237690000002", "Marie K.",
                properties.clientPassword(), Role.CLIENT, null));
        UserSummary operator = users.createUser(new NewUser(OPERATOR_EMAIL, "+23566000099", "Opérateur démo",
                properties.operatorPassword(), Role.OPERATOR, null));
        UserSummary admin = users.createUser(new NewUser(ADMIN_EMAIL, "+237690000099", "Admin démo", properties.adminPassword(),
                Role.ADMIN, null));

        Actor aminaActor = new Actor(amina.id(), Role.CLIENT);
        Actor jeanActor = new Actor(jean.id(), Role.CLIENT);
        Actor marieActor = new Actor(marie.id(), Role.CLIENT);
        Actor operatorActor = new Actor(operator.id(), Role.OPERATOR);

        // Amina D. : résidente au Tchad, KYC soumis (prêt pour la validation en direct du scénario S1).
        submitKyc(aminaActor, new Identity("D.", "Amina", LocalDate.of(1992, 3, 14), "TD", "+23566000001",
                AMINA_EMAIL, "Quartier Moursal (adresse fictive)", "N'Djamena", "TD-DEMO-000001",
                LocalDate.of(2021, 1, 15), LocalDate.of(2031, 1, 14)));

        // Jean M. : résident au Cameroun, KYC validé.
        KycFileView jeanKyc = submitKyc(jeanActor, new Identity("M.", "Jean", LocalDate.of(1988, 7, 2), "CM",
                "+237690000001", JEAN_EMAIL, "Quartier Bastos (adresse fictive)", "Yaoundé", "CM-DEMO-000001",
                LocalDate.of(2022, 5, 10), LocalDate.of(2032, 5, 9)));
        kyc.validate(operatorActor, jeanKyc.id(), jeanKyc.version());

        // Marie K. : résidente au Cameroun, KYC validé, commerçante.
        KycFileView marieKyc = submitKyc(marieActor, new Identity("K.", "Marie", LocalDate.of(1990, 9, 21), "CM",
                "+237690000002", MARIE_EMAIL, "Quartier Akwa (adresse fictive)", "Douala", "CM-DEMO-000002",
                LocalDate.of(2022, 6, 1), LocalDate.of(2032, 5, 31)));
        kyc.validate(operatorActor, marieKyc.id(), marieKyc.version());

        // IFK-DEMO-0001 : Jean M., 5 000 000 XAF, Tchad vers Cameroun, payé, avec un journal complet.
        TransferView first = createTransfer(jeanActor, "TD", "CM", 5_000_000L,
                new NewTransfer.Beneficiary("Paul N.", "+237690000201", "CM", PayoutMethod.BANK_TRANSFER,
                        Map.of("bankName", "Banque partenaire Cameroun (démo)", "accountNumber", "CM-DEMO-000201")));
        LocalDate today = BusinessTime.today(clock);
        first = transfers.submitDepositProof(jeanActor, first.id(), new DepositProofCommand(first.version(), today,
                "DEPOT-DEMO-0001", banks.get("TD").id(), "bordereau-depot.png", specimen("bordereau-depot.png")),
                null).value();
        first = transfers.confirmDeposit(operatorActor, first.id(), first.version());
        first = transfers.startProcessing(operatorActor, first.id(), first.version());
        transfers.markPaid(operatorActor, first.id(), first.version());

        // IFK-DEMO-0002 : Jean M., 1 500 000 XAF, Cameroun vers Tchad, en attente de dépôt.
        createTransfer(jeanActor, "CM", "TD", 1_500_000L,
                new NewTransfer.Beneficiary("Fatimé A.", "+23566000202", "TD", PayoutMethod.MOBILE_MONEY,
                        Map.of("operator", "DEMO_TD_MM1", "walletPhone", "+23566000202")));

        loadNetwork(new Actor(admin.id(), Role.ADMIN), operatorActor, jeanActor, marieActor);
    }

    /** Un super partenaire par pays, chacun avec un agent qu'il a créé et approvisionné en UV fictifs. */
    private void loadNetwork(Actor admin, Actor operator, Actor jean, Actor marie) {
        Actor agentCm = null;
        for (Partner p : List.of(
                new Partner("TD", "N'Djamena", PARTNER_TD_EMAIL, "+23566000301", "Moundou", AGENT_TD_EMAIL, "+23566000302"),
                new Partner("CM", "Douala", PARTNER_CM_EMAIL, "+237690000301", "Yaoundé", AGENT_CM_EMAIL,
                        "+237690000302"))) {
            AgencyView partner = agencies.createSuperPartner(admin, p.country(), newAgency(
                    "Super partenaire " + p.city() + " (démo)", p.city(), p.email(), p.phone()));
            Actor partnerActor = new Actor(partner.managerUserId(), Role.SUPER_PARTNER);
            UvRequestView request = agencies.requestUv(partnerActor, 10_000_000L, "VERSEMENT-DEMO");
            agencies.approve(operator, request.id(), request.version());
            AgencyView agent = agencies.createAgent(partnerActor, newAgency("Agent " + p.agentCity() + " (démo)",
                    p.agentCity(), p.agentEmail(), p.agentPhone()));
            agent = agencies.setPermissions(admin, agent.id(), Set.of(AgencyPermission.CASH_COLLECTION), agent.version());
            agencies.supply(partnerActor, agent.id(), 2_000_000L, "ESPECES-DEMO", "demo-" + p.country());
            agentCm = new Actor(agent.managerUserId(), Role.AGENT);
        }
        // Portefeuilles camerounais : Jean a reçu un dépôt, Marie tient une boutique.
        wallets.activate(jean, properties.walletPin());
        wallets.activate(marie, properties.walletPin());
        wallets.deposit(agentCm, "+237690000001", 100_000L, "demo-depot");
        wallets.createMerchant("Boutique Marie (démo)", "+237690000002");
    }

    private record Partner(String country, String city, String email, String phone, String agentCity,
            String agentEmail, String agentPhone) {
    }

    private NewAgency newAgency(String name, String city, String email, String phone) {
        return new NewAgency(name, city, "Adresse fictive",
                new NewAgency.Manager(email, phone, "Responsable " + city, properties.agentPassword()));
    }

    /** Points de collecte, points de retrait et opérateurs Mobile Money fictifs. Renvoie le compte bancaire par pays. */
    private Map<String, CollectionPointView> loadCollection() {
        Map<String, CollectionPointView> banks = new LinkedHashMap<>();
        banks.put("TD", collection.createCollectionPoint(new CollectionPointCommand("TD", CollectionChannel.BANK,
                "Banque partenaire, compte de démonstration",
                Map.of("bankName", "Banque partenaire (démo)", "accountName", "IFRIK DEMO TCHAD",
                        "accountNumber", "TD-DEMO-0000-0001"),
                Availability.AVAILABLE, 1)));
        collection.createCollectionPoint(new CollectionPointCommand("TD", CollectionChannel.PARTNER,
                "Point de collecte partenaire, démo",
                Map.of("address", "Avenue fictive, N'Djamena", "openingHours", "Du lundi au samedi, 8 h à 17 h"),
                Availability.AVAILABLE, 2));
        collection.createCollectionPoint(new CollectionPointCommand("TD", CollectionChannel.MOBILE_MONEY,
                "Mobile Money", Map.of(), Availability.COMING_SOON, 3));
        banks.put("CM", collection.createCollectionPoint(new CollectionPointCommand("CM", CollectionChannel.BANK,
                "Banque partenaire, compte de démonstration",
                Map.of("bankName", "Banque partenaire (démo)", "accountName", "IFRIK DEMO CAMEROUN",
                        "accountNumber", "CM-DEMO-0000-0001"),
                Availability.AVAILABLE, 1)));
        collection.createCollectionPoint(new CollectionPointCommand("CM", CollectionChannel.PARTNER,
                "Point de collecte partenaire, démo",
                Map.of("address", "Boulevard fictif, Douala", "openingHours", "Du lundi au samedi, 8 h à 17 h"),
                Availability.AVAILABLE, 2));
        collection.createCollectionPoint(new CollectionPointCommand("CM", CollectionChannel.MOBILE_MONEY,
                "Mobile Money", Map.of(), Availability.COMING_SOON, 3));

        collection.createPayoutPoint("TD", "Agence partenaire Centre (démo)", "N'Djamena", "Rue fictive 1");
        collection.createPayoutPoint("TD", "Agence partenaire Sud (démo)", "Moundou", "Rue fictive 2");
        collection.createPayoutPoint("CM", "Agence partenaire Akwa (démo)", "Douala", "Rue fictive 3");
        collection.createPayoutPoint("CM", "Agence partenaire Centre (démo)", "Yaoundé", "Rue fictive 4");

        for (PayoutMethodView option : collection.payoutOptions()) {
            if (option.method() == PayoutMethod.MOBILE_MONEY) {
                String c = option.country();
                collection.updatePayoutOption(option.id(), Availability.AVAILABLE, List.of(
                        new MobileOperator("DEMO_" + c + "_MM1", "Opérateur mobile A (démo)"),
                        new MobileOperator("DEMO_" + c + "_MM2", "Opérateur mobile B (démo)")), option.version());
            }
        }
        return banks;
    }

    private record Identity(String lastName, String firstNames, LocalDate birthDate, String country, String phone,
            String email, String addressLine, String city, String idNumber, LocalDate idIssueDate,
            LocalDate idExpiryDate) {
    }

    private KycFileView submitKyc(Actor client, Identity id) {
        List<KycDraft.ConsentAcceptance> consents = kyc.getMine(client).requiredConsents().stream()
                .map(r -> new KycDraft.ConsentAcceptance(r.code(), r.textVersion())).toList();
        KycFileView file = kyc.saveDraft(client, new KycDraft("INDIVIDUAL", id.lastName(), id.firstNames(),
                id.birthDate(), id.country(), id.country(), id.phone(), id.email(), id.addressLine(), id.city(), "CNI",
                id.idNumber(), id.idIssueDate(), id.idExpiryDate(), consents, null));
        kyc.uploadDocument(client, KycSide.FRONT, "cni-recto.png", specimen("cni-recto.png"));
        file = kyc.uploadDocument(client, KycSide.BACK, "cni-verso.png", specimen("cni-verso.png"));
        return kyc.submit(client, file.version());
    }

    private TransferView createTransfer(Actor client, String origin, String destination, long amount,
            NewTransfer.Beneficiary beneficiary) {
        Quote quote = transfers.quote(client, origin, destination, amount);
        return transfers.create(client, new NewTransfer(origin, destination, amount, quote.totalXaf(), null, beneficiary),
                null).value();
    }

    private static byte[] specimen(String name) {
        try (InputStream in = new ClassPathResource("demo/" + name).getInputStream()) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException("Spécimen de démonstration introuvable : " + name, e);
        }
    }
}
