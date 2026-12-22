-- Module wallet : portefeuille du client, retraits à confirmer et marchands (ADR 0004). Les soldes sont dans uv_account.

create table wallet (
    id           uuid primary key,
    user_id      uuid        not null references app_user (id),
    country      char(2)     not null references country (code),
    pin_hash     varchar(100) null,
    pin_attempts int         not null default 0,
    status       varchar(20) not null,
    created_at   timestamptz not null,
    updated_at   timestamptz not null,
    version      bigint      not null default 0,
    constraint uq_wallet_user unique (user_id),
    constraint ck_wallet_status check (status in ('ACTIVE', 'SUSPENDED'))
);

create table wallet_withdrawal (
    id         uuid primary key,
    user_id    uuid        not null references app_user (id),
    agency_id  uuid        not null references agency (id),
    amount_xaf bigint      not null,
    fee_xaf    bigint      not null,
    tax_xaf    bigint      not null,
    status     varchar(20) not null,
    expires_at timestamptz not null,
    decided_at timestamptz null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    version    bigint      not null default 0,
    constraint ck_wallet_withdrawal_status check (status in ('PENDING', 'CONFIRMED', 'REFUSED')),
    constraint ck_wallet_withdrawal_amounts check (amount_xaf > 0 and fee_xaf >= 0 and tax_xaf >= 0)
);

create index ix_wallet_withdrawal_user on wallet_withdrawal (user_id, created_at);
create index ix_wallet_withdrawal_agency on wallet_withdrawal (agency_id, created_at);

create sequence merchant_code_seq start with 100001 increment by 1;

create table merchant (
    id         uuid primary key,
    code       varchar(10)  not null,
    name       varchar(150) not null,
    user_id    uuid         not null references app_user (id),
    active     boolean      not null default true,
    created_at timestamptz  not null,
    updated_at timestamptz  not null,
    version    bigint       not null default 0,
    constraint uq_merchant_code unique (code)
);
