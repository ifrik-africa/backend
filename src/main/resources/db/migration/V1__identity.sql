-- Module identity : comptes et jetons de rafraîchissement (ADR 0002).

create table app_user (
    id            uuid primary key,
    email         varchar(254) not null,
    phone         varchar(16)  not null,
    display_name  varchar(120) not null,
    password_hash varchar(100) not null,
    role          varchar(20)  not null,
    enabled       boolean      not null default true,
    created_by    uuid         null references app_user (id),
    created_at    timestamptz  not null,
    updated_at    timestamptz  not null,
    version       bigint       not null default 0,
    constraint uq_app_user_email unique (email),
    constraint uq_app_user_phone unique (phone),
    constraint ck_app_user_email_lower check (email = lower(email)),
    constraint ck_app_user_phone_e164 check (phone ~ '^\+[1-9][0-9]{7,14}$'),
    constraint ck_app_user_role check (role in ('CLIENT', 'OPERATOR', 'ADMIN'))
);

create table refresh_token (
    id          uuid primary key,
    user_id     uuid        not null references app_user (id),
    family_id   uuid        not null,
    token_hash  char(64)    not null,
    issued_at   timestamptz not null,
    expires_at  timestamptz not null,
    consumed_at timestamptz null,
    replaced_by uuid        null,
    revoked_at  timestamptz null,
    constraint uq_refresh_token_hash unique (token_hash)
);

create index ix_refresh_token_family on refresh_token (family_id);
create index ix_refresh_token_user on refresh_token (user_id);
