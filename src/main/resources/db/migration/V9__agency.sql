-- Réseau de distribution et grand livre des UV (ADR 0004) : IFRIK -> super partenaire -> agent -> client.
-- 1 UV = 1 XAF. Chaque écriture débite un compte et crédite l'autre : la somme des soldes vaut toujours 0.

-- ------------------------------------------------------------------ grand livre (module ledger)

create table uv_account (
    id          uuid primary key,
    kind        varchar(20)  not null,
    owner_id    uuid         null,
    label       varchar(200) not null,
    balance_xaf bigint       not null default 0,
    constraint uq_uv_account_owner unique nulls not distinct (kind, owner_id),
    constraint ck_uv_account_kind check (kind in ('ISSUER', 'FEES', 'TAX', 'FLOAT', 'COMMISSION', 'WALLET')),
    -- Comptes d'IFRIK : émetteur, frais et taxes, un seul de chaque et sans propriétaire.
    constraint ck_uv_account_owner check ((kind in ('ISSUER', 'FEES', 'TAX')) = (owner_id is null)),
    -- L'émetteur est négatif par nature ; les frais aussi, quand les commissions les dépassent.
    constraint ck_uv_account_balance check (kind in ('ISSUER', 'FEES') or balance_xaf >= 0)
);

insert into uv_account (id, kind, label) values
    ('00000000-0000-0000-0000-000000000001', 'ISSUER', 'IFRIK'),
    ('00000000-0000-0000-0000-000000000002', 'FEES', 'IFRIK (frais et commissions)'),
    ('00000000-0000-0000-0000-000000000003', 'TAX', 'Taxe à reverser à l''État');

create table uv_operation (
    id                       bigint generated always as identity primary key,
    group_id                 uuid         not null,
    type                     varchar(30)  not null,
    from_account_id          uuid         not null references uv_account (id),
    to_account_id            uuid         not null references uv_account (id),
    amount_xaf               bigint       not null,
    from_balance_after_xaf   bigint       not null,
    to_balance_after_xaf     bigint       not null,
    transfer_id              uuid         null references transfer (id),
    reference                varchar(100) null,
    actor_user_id            uuid         not null references app_user (id),
    idempotency_key          varchar(64)  null,
    idempotency_request_hash char(64)     null,
    created_at               timestamptz  not null,
    constraint ck_uv_operation_type check (type in ('ISSUE', 'SUPPLY', 'RETURN', 'CASH_IN', 'CASH_OUT', 'DEPOSIT',
        'WITHDRAWAL', 'P2P', 'MERCHANT_PAYMENT', 'TRANSFER_PAYMENT', 'FEE', 'TAX', 'COMMISSION', 'COMMISSION_PAYOUT')),
    constraint ck_uv_operation_amount check (amount_xaf > 0),
    constraint ck_uv_operation_accounts check (from_account_id <> to_account_id),
    constraint uq_uv_operation_transfer unique (transfer_id, type),
    constraint uq_uv_operation_idempotency unique (actor_user_id, idempotency_key)
);

create index ix_uv_operation_from on uv_operation (from_account_id, id);
create index ix_uv_operation_to on uv_operation (to_account_id, id);

-- Barème par pays et par opération, modifiable par l'admin. Taux en points de base (100 = 1 %).
create table uv_tariff (
    id             uuid primary key,
    country        char(2)     not null references country (code),
    type           varchar(30) not null,
    min_amount_xaf bigint      not null,
    max_amount_xaf bigint      not null,
    fee_rate_bp    int         not null,
    fee_min_xaf    bigint      not null,
    fee_max_xaf    bigint      not null,
    tax_rate_bp    int         not null,
    tax_flat_xaf   bigint      not null,
    agent_commission_bp         int not null,
    super_partner_commission_bp int not null,
    created_at     timestamptz not null default now(),
    updated_at     timestamptz not null default now(),
    version        bigint      not null default 0,
    constraint uq_uv_tariff unique (country, type),
    constraint ck_uv_tariff_type check (type in ('DEPOSIT', 'WITHDRAWAL', 'P2P', 'MERCHANT_PAYMENT', 'CASH_IN', 'CASH_OUT')),
    constraint ck_uv_tariff_amounts check (min_amount_xaf > 0 and max_amount_xaf >= min_amount_xaf
        and fee_min_xaf >= 0 and fee_max_xaf >= fee_min_xaf and tax_flat_xaf >= 0),
    constraint ck_uv_tariff_rates check (fee_rate_bp between 0 and 10000 and tax_rate_bp between 0 and 10000
        and agent_commission_bp between 0 and 10000 and super_partner_commission_bp between 0 and 10000)
);

-- Valeurs de démonstration, proches des tarifs camerounais publiés mais À VALIDER avant tout usage réel.
insert into uv_tariff (id, country, type, min_amount_xaf, max_amount_xaf, fee_rate_bp, fee_min_xaf, fee_max_xaf,
    tax_rate_bp, tax_flat_xaf, agent_commission_bp, super_partner_commission_bp)
select gen_random_uuid(), c.code, t.type, t.min_amount, t.max_amount, t.fee_bp, t.fee_min, t.fee_max,
    case when c.code = 'CM' then t.tax_bp else 0 end, case when c.code = 'CM' then t.tax_flat else 0 end,
    t.agent_bp, t.partner_bp
from country c cross join (values
    ('DEPOSIT',          100, 1000000,  0,   0,  0,    0,  0, 30, 10),
    ('WITHDRAWAL',       100, 500000,   150, 50, 4000, 20, 4, 50, 15),
    ('P2P',              100, 1000000,  0,   0,  0,    20, 4, 0,  0),
    ('MERCHANT_PAYMENT', 100, 1000000,  0,   0,  0,    0,  0, 0,  0),
    ('CASH_IN',          1,   60000000, 0,   0,  0,    0,  0, 30, 10),
    ('CASH_OUT',         1,   60000000, 0,   0,  0,    0,  0, 50, 15)
) as t (type, min_amount, max_amount, fee_bp, fee_min, fee_max, tax_bp, tax_flat, agent_bp, partner_bp);

-- ------------------------------------------------------------------ réseau (module agency)

create sequence agency_code_seq start with 1 increment by 1;

create table agency (
    id                        uuid primary key,
    code                      varchar(20)  not null,
    name                      varchar(150) not null,
    type                      varchar(20)  not null,
    super_partner_id          uuid         null references agency (id),
    manager_user_id           uuid         not null references app_user (id),
    country                   char(2)      not null references country (code),
    city                      varchar(100) not null,
    address                   varchar(200) null,
    status                    varchar(20)  not null,
    low_balance_threshold_xaf bigint       not null default 0,
    created_at                timestamptz  not null,
    updated_at                timestamptz  not null,
    version                   bigint       not null default 0,
    constraint uq_agency_code unique (code),
    constraint uq_agency_manager unique (manager_user_id),
    constraint ck_agency_type check (type in ('SUPER_PARTNER', 'AGENT')),
    constraint ck_agency_super_partner check ((type = 'AGENT') = (super_partner_id is not null)),
    constraint ck_agency_status check (status in ('ACTIVE', 'SUSPENDED')),
    constraint ck_agency_threshold check (low_balance_threshold_xaf >= 0)
);

create index ix_agency_super_partner on agency (super_partner_id);

create table uv_request (
    id                uuid primary key,
    agency_id         uuid         not null references agency (id),
    amount_xaf        bigint       not null,
    payment_reference varchar(100) null,
    status            varchar(20)  not null,
    reason            text         null,
    decided_by        uuid         null references app_user (id),
    decided_at        timestamptz  null,
    created_at        timestamptz  not null,
    updated_at        timestamptz  not null,
    version           bigint       not null default 0,
    constraint ck_uv_request_amount check (amount_xaf > 0),
    constraint ck_uv_request_status check (status in ('PENDING', 'APPROVED', 'REJECTED'))
);

create index ix_uv_request_agency on uv_request (agency_id, created_at);
create index ix_uv_request_status on uv_request (status, created_at);

-- Code secret du retrait en espèces : la référence seule se devine (elle est séquentielle).
alter table transfer add column pickup_code varchar(8) null;
alter table transfer add column pickup_attempts int not null default 0;
