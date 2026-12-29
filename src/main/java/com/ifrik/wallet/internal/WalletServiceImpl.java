package com.ifrik.wallet.internal;

import com.ifrik.agency.AgentDesk.Desk;
import com.ifrik.agency.AgentDesk;
import com.ifrik.collection.CollectionCatalog;
import com.ifrik.collection.CountryView;
import com.ifrik.identity.UserDirectory;
import com.ifrik.identity.UserSummary;
import com.ifrik.kyc.KycQueries;
import com.ifrik.ledger.Account;
import com.ifrik.ledger.Charge;
import com.ifrik.ledger.Ledger.Entry;
import com.ifrik.ledger.Ledger.Receipt;
import com.ifrik.ledger.Ledger;
import com.ifrik.ledger.Tariffs;
import com.ifrik.ledger.UvOperationType;
import com.ifrik.ledger.UvOperationView;
import com.ifrik.shared.Actor;
import com.ifrik.shared.ApiException;
import com.ifrik.shared.BusinessTime;
import com.ifrik.shared.Canonical;
import com.ifrik.shared.ErrorCode;
import com.ifrik.shared.Hashing;
import com.ifrik.shared.PageResponse;
import com.ifrik.shared.Phones;
import com.ifrik.shared.Role;
import com.ifrik.shared.Versions;
import com.ifrik.transfer.WalletTransfers;
import com.ifrik.wallet.MerchantView;
import com.ifrik.wallet.PaymentQuote;
import com.ifrik.wallet.PinStatus;
import com.ifrik.wallet.WalletNotice.Kind;
import com.ifrik.wallet.WalletNotice;
import com.ifrik.wallet.WalletService;
import com.ifrik.wallet.WalletStatus;
import com.ifrik.wallet.WalletView;
import com.ifrik.wallet.WithdrawalStatus;
import com.ifrik.wallet.WithdrawalView;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class WalletServiceImpl implements WalletService {

    /** Sorties d'argent comptées dans les plafonds du jour et du mois. */
    private static final Set<UvOperationType> SPENDING = Set.of(UvOperationType.P2P, UvOperationType.WITHDRAWAL,
            UvOperationType.MERCHANT_PAYMENT, UvOperationType.TRANSFER_PAYMENT);

    private final WalletRepository wallets;
    private final WithdrawalRepository withdrawals;
    private final MerchantRepository merchants;
    private final WalletPins pins;
    private final WalletProperties limits;
    private final Ledger ledger;
    private final Tariffs tariffs;
    private final AgentDesk desks;
    private final WalletTransfers transfers;
    private final UserDirectory users;
    private final KycQueries kyc;
    private final CollectionCatalog catalog;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final TransactionTemplate tx;

    WalletServiceImpl(WalletRepository wallets, WithdrawalRepository withdrawals, MerchantRepository merchants,
            WalletPins pins, WalletProperties limits, Ledger ledger, Tariffs tariffs, AgentDesk desks,
            WalletTransfers transfers, UserDirectory users, KycQueries kyc, CollectionCatalog catalog,
            ApplicationEventPublisher events, Clock clock, PlatformTransactionManager transactionManager) {
        this.wallets = wallets;
        this.withdrawals = withdrawals;
        this.merchants = merchants;
        this.pins = pins;
        this.limits = limits;
        this.ledger = ledger;
        this.tariffs = tariffs;
        this.desks = desks;
        this.transfers = transfers;
        this.users = users;
        this.kyc = kyc;
        this.catalog = catalog;
        this.events = events;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
    }

    // ---------------------------------------------------------------- client

    @Override
    @Transactional
    public WalletView activate(Actor client, String pin) {
        requireRole(client, Role.CLIENT);
        if (kyc.isExpired(client.userId())) {
            throw new ApiException(ErrorCode.KYC_EXPIRED);
        }
        if (!kyc.isValidated(client.userId())) {
            throw new ApiException(ErrorCode.KYC_NOT_VALIDATED,
                    "Finalisez la vérification de votre identité pour ouvrir un portefeuille.");
        }
        if (wallets.findByUserId(client.userId()).isPresent()) {
            throw new ApiException(ErrorCode.CONFLICT, "Votre portefeuille est déjà ouvert.");
        }
        UserSummary user = user(client.userId());
        String country = catalog.countries().stream().filter(c -> user.phone().startsWith(c.phonePrefix()))
                .map(CountryView::code).findFirst().orElseThrow(() -> new ApiException(ErrorCode.CORRIDOR_NOT_AVAILABLE,
                        "Le portefeuille n'est pas disponible dans le pays de votre numéro de téléphone."));
        wallets.saveAndFlush(new Wallet(client.userId(), country, pins.hash(pin)));
        ledger.open(Account.walletOf(client.userId()), user.displayName() + " " + user.phone());
        return get(client.userId());
    }

    @Override
    @Transactional(readOnly = true)
    public WalletView mine(Actor client) {
        return view(own(client));
    }

    @Override
    public WalletView changePin(Actor client, String currentPin, String newPin) {
        if (mine(client).pinStatus() != PinStatus.TO_CHOOSE) {
            pins.check(client.userId(), currentPin);
        }
        String hash = pins.hash(newPin);
        return tx.execute(status -> {
            Wallet wallet = lockActive(client);
            wallet.setPinHash(hash);
            return view(wallets.saveAndFlush(wallet));
        });
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<UvOperationView> myOperations(Actor client, Pageable pageable) {
        return ledger.operations(Account.walletOf(own(client).getUserId()), pageable);
    }

    @Override
    @Transactional(readOnly = true)
    public PaymentQuote quoteTransfer(Actor client, String phone, Long amountXaf) {
        Wallet from = own(client);
        Holder to = recipient(from, phone);
        return quote(to.name(), tariffs.charge(from.getCountry(), UvOperationType.P2P, amountXaf));
    }

    @Override
    public WalletView transfer(Actor client, String phone, Long amountXaf, String pin, String idempotencyKey) {
        String hash = hash(UvOperationType.P2P, Phones.normalize(phone), amountXaf);
        pins.check(client.userId(), pin);
        ledger.once(client.userId(), idempotencyKey, hash, key -> {
            Wallet from = lockActive(client);
            Holder to = recipient(from, phone);
            Charge charge = tariffs.charge(from.getCountry(), UvOperationType.P2P, amountXaf);
            Receipt receipt = spend(from, UvOperationType.P2P, Account.walletOf(to.userId()), charge, null, key, hash);
            requireRoom(receipt, to.userId());
            notice(to.userId(), Kind.MONEY_RECEIVED, amountXaf, user(client.userId()).displayName(), null);
        });
        return mine(client);
    }

    @Override
    @Transactional(readOnly = true)
    public PaymentQuote quotePayment(Actor client, String merchantCode, Long amountXaf) {
        Wallet from = own(client);
        Merchant merchant = payable(from, merchantCode);
        return quote(merchant.getName(),
                tariffs.charge(from.getCountry(), UvOperationType.MERCHANT_PAYMENT, amountXaf));
    }

    @Override
    public WalletView pay(Actor client, String merchantCode, Long amountXaf, String reference, String pin,
            String idempotencyKey) {
        String label = reference == null || reference.isBlank() ? null : reference.strip();
        String hash = hash(UvOperationType.MERCHANT_PAYMENT, merchantCode, amountXaf, label);
        pins.check(client.userId(), pin);
        ledger.once(client.userId(), idempotencyKey, hash, key -> {
            Wallet from = lockActive(client);
            Merchant merchant = payable(from, merchantCode);
            Charge charge = tariffs.charge(from.getCountry(), UvOperationType.MERCHANT_PAYMENT, amountXaf);
            String full = merchant.getCode() + (label == null ? "" : " " + label);
            spend(from, UvOperationType.MERCHANT_PAYMENT, Account.walletOf(merchant.getUserId()), charge, full, key,
                    hash);
            notice(merchant.getUserId(), Kind.PAYMENT_RECEIVED, amountXaf, user(client.userId()).displayName(), null);
        });
        return mine(client);
    }

    /** Sans clé d'idempotence : le statut et la version du transfert empêchent de payer deux fois. */
    @Override
    public WalletView payIfrikTransfer(Actor client, UUID transferId, Long version, String pin) {
        pins.check(client.userId(), pin);
        tx.executeWithoutResult(status -> {
            Wallet from = lockActive(client);
            WalletTransfers.Paid paid = transfers.pay(client, transferId, version);
            if (!paid.originCountry().equals(from.getCountry())) {
                throw new ApiException(ErrorCode.CORRIDOR_NOT_AVAILABLE,
                        "Ce transfert part d'un autre pays que votre portefeuille.");
            }
            requireWithinLimits(from, paid.totalXaf());
            ledger.post(client.userId(), null, null, List.of(new Entry(UvOperationType.TRANSFER_PAYMENT,
                    Account.walletOf(client.userId()), Account.ISSUER, paid.totalXaf(), paid.id(), paid.reference())));
        });
        return mine(client);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<WithdrawalView> myWithdrawals(Actor client, Pageable pageable) {
        return withdrawalViews(withdrawals.findByUserId(own(client).getUserId(), pageable));
    }

    @Override
    public WithdrawalView confirmWithdrawal(Actor client, UUID withdrawalId, Long version, String pin) {
        pins.check(client.userId(), pin);
        return tx.execute(status -> {
            Wallet from = lockActive(client);
            Withdrawal w = ownWithdrawal(client, withdrawalId, version);
            w.decide(WithdrawalStatus.CONFIRMED, clock.instant());
            withdrawals.saveAndFlush(w);
            Desk desk = desks.active(w.getAgencyId());
            Charge charge = w.charge();
            requireWithinLimits(from, charge.amountXaf());
            desks.post(desk, client.userId(), null, null, entries(from, UvOperationType.WITHDRAWAL,
                    Account.floatOf(desk.agencyId()), charge, null));
            notice(desk.managerUserId(), Kind.WITHDRAWAL_CONFIRMED, charge.amountXaf(),
                    user(client.userId()).displayName(), w.getId());
            return withdrawalView(w, user(client.userId()), desk);
        });
    }

    @Override
    @Transactional
    public WithdrawalView refuseWithdrawal(Actor client, UUID withdrawalId, Long version) {
        requireRole(client, Role.CLIENT);
        Withdrawal w = ownWithdrawal(client, withdrawalId, version);
        w.decide(WithdrawalStatus.REFUSED, clock.instant());
        withdrawals.saveAndFlush(w);
        Desk desk = desks.any(w.getAgencyId());
        notice(desk.managerUserId(), Kind.WITHDRAWAL_REFUSED, w.charge().amountXaf(),
                user(client.userId()).displayName(), w.getId());
        return withdrawalView(w, user(client.userId()), desk);
    }

    // ---------------------------------------------------------------- agent

    @Override
    @Transactional(readOnly = true)
    public String holderName(Actor agent, String phone) {
        return holder(desks.mine(agent).country(), phone).name();
    }

    @Override
    public void deposit(Actor agent, String phone, Long amountXaf, String idempotencyKey) {
        String hash = hash(UvOperationType.DEPOSIT, Phones.normalize(phone), amountXaf);
        ledger.once(agent.userId(), idempotencyKey, hash, key -> {
            Desk desk = desks.mine(agent);
            Holder to = holder(desk.country(), phone);
            Charge charge = tariffs.charge(desk.country(), UvOperationType.DEPOSIT, amountXaf);
            Account wallet = Account.walletOf(to.userId());
            // Frais éventuels pris sur le montant déposé, jamais sur les UV de l'agent.
            Receipt receipt = desks.post(desk, agent.userId(), key, hash, List.of(
                    Entry.of(UvOperationType.DEPOSIT, Account.floatOf(desk.agencyId()), wallet, charge.amountXaf(), null),
                    Entry.of(UvOperationType.FEE, wallet, Account.FEES, charge.feeXaf(), null),
                    Entry.of(UvOperationType.TAX, wallet, Account.TAX, charge.taxXaf(), null)));
            requireRoom(receipt, to.userId());
            notice(to.userId(), Kind.DEPOSIT_RECEIVED, amountXaf, desk.name(), null);
        });
    }

    @Override
    @Transactional
    public WithdrawalView requestWithdrawal(Actor agent, String phone, Long amountXaf) {
        Desk desk = desks.mine(agent);
        Holder from = holder(desk.country(), phone);
        Charge charge = tariffs.charge(desk.country(), UvOperationType.WITHDRAWAL, amountXaf);
        Withdrawal w = withdrawals.saveAndFlush(new Withdrawal(from.userId(), desk.agencyId(), charge,
                clock.instant().plus(limits.withdrawalTimeout())));
        notice(from.userId(), Kind.WITHDRAWAL_TO_CONFIRM, amountXaf, desk.name(), w.getId());
        return withdrawalView(w, user(from.userId()), desk);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<WithdrawalView> deskWithdrawals(Actor agent, Pageable pageable) {
        return withdrawalViews(withdrawals.findByAgencyId(desks.mine(agent).agencyId(), pageable));
    }

    // ---------------------------------------------------------------- IFRIK

    @Override
    @Transactional(readOnly = true)
    public WalletView get(UUID userId) {
        return view(load(userId));
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<UvOperationView> operations(UUID userId, Pageable pageable) {
        return ledger.operations(Account.walletOf(load(userId).getUserId()), pageable);
    }

    @Override
    @Transactional
    public WalletView setStatus(UUID userId, WalletStatus status, Long version) {
        Wallet wallet = load(userId);
        Versions.check(version, wallet.getVersion());
        wallet.setStatus(status);
        return view(wallets.saveAndFlush(wallet));
    }

    @Override
    @Transactional
    public WalletView resetPin(UUID userId) {
        Wallet wallet = wallets.lockByUserId(userId).orElseThrow(WalletServiceImpl::walletNotFound);
        wallet.setPinHash(null);
        notice(userId, Kind.PIN_RESET, null, null, null);
        return view(wallets.saveAndFlush(wallet));
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<MerchantView> merchants(Pageable pageable) {
        Page<Merchant> page = merchants.findAll(pageable);
        Map<UUID, String> countries = wallets
                .findByUserIdIn(page.getContent().stream().map(Merchant::getUserId).toList()).stream()
                .collect(Collectors.toMap(Wallet::getUserId, Wallet::getCountry));
        return PageResponse.of(page, m -> merchantView(m, countries.get(m.getUserId())));
    }

    @Override
    @Transactional
    public MerchantView createMerchant(String name, String ownerPhone) {
        Wallet owner = users.findByPhone(ownerPhone).flatMap(u -> wallets.findByUserId(u.id()))
                .orElseThrow(() -> ApiException.validation("ownerPhone", "Aucun portefeuille à ce numéro."));
        return merchantView(merchants.saveAndFlush(new Merchant(Long.toString(merchants.nextCode()), name.strip(),
                owner.getUserId())), owner.getCountry());
    }

    @Override
    @Transactional
    public MerchantView setMerchantActive(UUID merchantId, boolean active, Long version) {
        Merchant merchant = merchants.findById(merchantId).orElseThrow(WalletServiceImpl::merchantNotFound);
        Versions.check(version, merchant.getVersion());
        merchant.setActive(active);
        return merchantView(merchants.saveAndFlush(merchant), load(merchant.getUserId()).getCountry());
    }

    // ---------------------------------------------------------------- mouvements

    private Receipt spend(Wallet from, UvOperationType type, Account to, Charge charge, String reference, String key,
            String hash) {
        requireWithinLimits(from, charge.amountXaf());
        return ledger.post(from.getUserId(), key, hash, entries(from, type, to, charge, reference));
    }

    private static List<Entry> entries(Wallet from, UvOperationType type, Account to, Charge charge,
            String reference) {
        Account wallet = Account.walletOf(from.getUserId());
        return List.of(Entry.of(type, wallet, to, charge.amountXaf(), reference),
                Entry.of(UvOperationType.FEE, wallet, Account.FEES, charge.feeXaf(), reference),
                Entry.of(UvOperationType.TAX, wallet, Account.TAX, charge.taxXaf(), reference));
    }

    private void requireWithinLimits(Wallet from, long amount) {
        LocalDate today = BusinessTime.today(clock);
        Account wallet = Account.walletOf(from.getUserId());
        if (ledger.spentSince(wallet, SPENDING, BusinessTime.startOfDay(today)) + amount > limits.dailyLimitXaf()) {
            throw new ApiException(ErrorCode.LIMIT_EXCEEDED, "Plafond du jour atteint : " + limits.dailyLimitXaf()
                    + " XAF.");
        }
        if (ledger.spentSince(wallet, SPENDING, BusinessTime.startOfDay(today.withDayOfMonth(1))) + amount
                > limits.monthlyLimitXaf()) {
            throw new ApiException(ErrorCode.LIMIT_EXCEEDED, "Plafond du mois atteint : " + limits.monthlyLimitXaf()
                    + " XAF.");
        }
    }

    /** Contrôlé après l'écriture, donc sur le vrai solde ; l'erreur annule tout. */
    private void requireRoom(Receipt receipt, UUID userId) {
        if (receipt.balances().get(Account.walletOf(userId)) > limits.maxBalanceXaf()) {
            throw new ApiException(ErrorCode.LIMIT_EXCEEDED, "Le portefeuille du destinataire a atteint son plafond.");
        }
    }

    private void notice(UUID recipient, Kind kind, Long amount, String counterparty, UUID withdrawalId) {
        events.publishEvent(new WalletNotice(UUID.randomUUID(), recipient, kind, amount, counterparty, withdrawalId,
                clock.instant()));
    }

    // ---------------------------------------------------------------- recherches

    private record Holder(UUID userId, String name) {
    }

    /** Titulaire d'un portefeuille actif de ce pays ; même réponse 404 pour tous les autres cas. */
    private Holder holder(String country, String phone) {
        return users.findByPhone(phone).filter(UserSummary::enabled)
                .filter(u -> wallets.findByUserId(u.id()).filter(w -> w.getCountry().equals(country)
                        && w.getStatus() == WalletStatus.ACTIVE).isPresent())
                .map(u -> new Holder(u.id(), u.displayName())).orElseThrow(WalletServiceImpl::walletNotFound);
    }

    private Holder recipient(Wallet from, String phone) {
        Holder to = holder(from.getCountry(), phone);
        if (to.userId().equals(from.getUserId())) {
            throw ApiException.validation("phone", "Vous ne pouvez pas vous envoyer de l'argent.");
        }
        return to;
    }

    private Merchant payable(Wallet from, String code) {
        Merchant merchant = merchants.findByCode(code == null ? "" : code.strip()).filter(Merchant::isActive)
                .filter(m -> wallets.findByUserId(m.getUserId()).filter(w -> w.getStatus() == WalletStatus.ACTIVE
                        && w.getCountry().equals(from.getCountry())).isPresent())
                .orElseThrow(WalletServiceImpl::merchantNotFound);
        if (merchant.getUserId().equals(from.getUserId())) {
            throw ApiException.validation("merchantCode", "Vous ne pouvez pas payer votre propre commerce.");
        }
        return merchant;
    }

    private Withdrawal ownWithdrawal(Actor client, UUID id, Long version) {
        Withdrawal w = withdrawals.findById(id).filter(x -> x.getUserId().equals(client.userId()))
                .orElseThrow(() -> ApiException.notFound("Retrait introuvable."));
        Versions.check(version, w.getVersion());
        return w;
    }

    private Wallet own(Actor client) {
        requireRole(client, Role.CLIENT);
        return wallets.findByUserId(client.userId())
                .orElseThrow(() -> new ApiException(ErrorCode.WALLET_NOT_ACTIVATED));
    }

    private Wallet lockActive(Actor client) {
        requireRole(client, Role.CLIENT);
        Wallet wallet = wallets.lockByUserId(client.userId())
                .orElseThrow(() -> new ApiException(ErrorCode.WALLET_NOT_ACTIVATED));
        if (wallet.getStatus() == WalletStatus.SUSPENDED) {
            throw new ApiException(ErrorCode.WALLET_SUSPENDED);
        }
        return wallet;
    }

    private Wallet load(UUID userId) {
        return wallets.findByUserId(userId).orElseThrow(WalletServiceImpl::walletNotFound);
    }

    private UserSummary user(UUID id) {
        return users.find(id).orElseThrow();
    }

    private static void requireRole(Actor actor, Role role) {
        if (actor.role() != role) {
            throw new ApiException(ErrorCode.ACCESS_DENIED);
        }
    }

    private static ApiException walletNotFound() {
        return ApiException.notFound("Aucun portefeuille actif à ce numéro dans ce pays.");
    }

    private static ApiException merchantNotFound() {
        return ApiException.notFound("Aucun marchand actif avec ce code dans votre pays.");
    }

    private static String hash(Object... parts) {
        return Hashing.sha256(Canonical.of(parts));
    }

    // ---------------------------------------------------------------- vues

    private static PaymentQuote quote(String name, Charge c) {
        return new PaymentQuote(name, c.amountXaf(), c.feeXaf(), c.taxXaf(), c.totalXaf());
    }

    private WalletView view(Wallet w) {
        UserSummary user = user(w.getUserId());
        return new WalletView(user.id(), user.displayName(), user.phone(), w.getCountry(), w.getStatus(),
                w.pinStatus(), ledger.balances(Account.Kind.WALLET, List.of(user.id())).get(user.id()),
                w.getCreatedAt(), w.getVersion());
    }

    private static MerchantView merchantView(Merchant m, String country) {
        return new MerchantView(m.getId(), m.getCode(), m.getName(), country, m.getUserId(), m.isActive(),
                m.getVersion());
    }

    private PageResponse<WithdrawalView> withdrawalViews(Page<Withdrawal> page) {
        Map<UUID, UserSummary> clients = users
                .findAll(page.getContent().stream().map(Withdrawal::getUserId).collect(Collectors.toSet()));
        Map<UUID, Desk> agents = page.getContent().stream().map(Withdrawal::getAgencyId).distinct()
                .collect(Collectors.toMap(Function.identity(), desks::any));
        return PageResponse.of(page,
                w -> withdrawalView(w, clients.get(w.getUserId()), agents.get(w.getAgencyId())));
    }

    private WithdrawalView withdrawalView(Withdrawal w, UserSummary client, Desk desk) {
        Instant now = clock.instant();
        Charge c = w.charge();
        return new WithdrawalView(w.getId(), client.displayName(), client.phone(), desk.code(), desk.name(),
                c.amountXaf(), c.feeXaf(), c.taxXaf(), c.totalXaf(), w.statusAt(now), w.getExpiresAt(),
                w.getDecidedAt(), w.getCreatedAt(), w.getVersion());
    }
}
