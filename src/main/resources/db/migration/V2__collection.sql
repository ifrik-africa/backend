-- Module collection : référentiels (pays, corridors, points de collecte, modes et points de réception).
-- Les lignes insérées ici sont des paramètres de structure présents dans tous les environnements,
-- pas des données de démo (ADR 0002, « Données de référence dans les migrations »).

create table country (
    code         char(2)      primary key,
    name         varchar(100) not null,
    phone_prefix varchar(5)   not null,
    currency     char(3)      not null,
    active       boolean      not null default true
);

create table corridor (
    id                  uuid primary key,
    origin_country      char(2) not null references country (code),
    destination_country char(2) not null references country (code),
    fee_rate_bp         int     not null,
    active              boolean not null default true,
    version             bigint  not null default 0,
    constraint uq_corridor unique (origin_country, destination_country),
    constraint ck_corridor_distinct check (origin_country <> destination_country),
    constraint ck_corridor_fee check (fee_rate_bp >= 0)
);

create table collection_point (
    id            uuid primary key,
    country       char(2)      not null references country (code),
    channel       varchar(20)  not null,
    label         varchar(150) not null,
    details       jsonb        not null default '{}'::jsonb,
    availability  varchar(20)  not null,
    display_order int          not null default 0,
    version       bigint       not null default 0,
    constraint ck_collection_point_channel check (channel in ('BANK', 'PARTNER', 'MOBILE_MONEY')),
    constraint ck_collection_point_availability check (availability in ('AVAILABLE', 'COMING_SOON'))
);

create index ix_collection_point_country on collection_point (country, display_order);

create table payout_option (
    id           uuid primary key,
    country      char(2)     not null references country (code),
    method       varchar(20) not null,
    availability varchar(20) not null,
    config       jsonb       not null default '{}'::jsonb,
    version      bigint      not null default 0,
    constraint uq_payout_option unique (country, method),
    constraint ck_payout_option_method check (method in ('BANK_TRANSFER', 'CASH_PICKUP', 'MOBILE_MONEY')),
    constraint ck_payout_option_availability check (availability in ('AVAILABLE', 'COMING_SOON'))
);

create table payout_point (
    id      uuid primary key,
    country char(2)      not null references country (code),
    name    varchar(150) not null,
    city    varchar(100) not null,
    address varchar(200) not null,
    active  boolean      not null default true
);

create index ix_payout_point_country on payout_point (country);

insert into country (code, name, phone_prefix, currency, active) values
    ('TD', 'Tchad', '+235', 'XAF', true),
    ('CM', 'Cameroun', '+237', 'XAF', true);

insert into corridor (id, origin_country, destination_country, fee_rate_bp, active) values
    ('7d1f4a52-0c3e-4b8e-9a51-1f0a6c2d3e01', 'TD', 'CM', 150, true),
    ('7d1f4a52-0c3e-4b8e-9a51-1f0a6c2d3e02', 'CM', 'TD', 150, true);

insert into payout_option (id, country, method, availability, config) values
    ('9b2e6c11-5d4f-4a7b-8c90-2e1b7d3f4a01', 'TD', 'BANK_TRANSFER', 'AVAILABLE', '{}'::jsonb),
    ('9b2e6c11-5d4f-4a7b-8c90-2e1b7d3f4a02', 'TD', 'CASH_PICKUP',   'AVAILABLE', '{}'::jsonb),
    ('9b2e6c11-5d4f-4a7b-8c90-2e1b7d3f4a03', 'TD', 'MOBILE_MONEY',  'AVAILABLE', '{"operators": []}'::jsonb),
    ('9b2e6c11-5d4f-4a7b-8c90-2e1b7d3f4a04', 'CM', 'BANK_TRANSFER', 'AVAILABLE', '{}'::jsonb),
    ('9b2e6c11-5d4f-4a7b-8c90-2e1b7d3f4a05', 'CM', 'CASH_PICKUP',   'AVAILABLE', '{}'::jsonb),
    ('9b2e6c11-5d4f-4a7b-8c90-2e1b7d3f4a06', 'CM', 'MOBILE_MONEY',  'AVAILABLE', '{"operators": []}'::jsonb);
