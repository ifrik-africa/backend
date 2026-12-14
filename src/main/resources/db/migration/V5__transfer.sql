-- Module transfer : transferts, justificatifs de dépôt et journal (chronologie client et notes internes).

create sequence transfer_reference_seq start with 1 increment by 1;

create table transfer (
    id                       uuid primary key,
    reference                varchar(20)  not null,
    sender_user_id           uuid         not null references app_user (id),
    origin_country           char(2)      not null references country (code),
    destination_country      char(2)      not null references country (code),
    amount_xaf               bigint       not null,
    fee_rate_bp              int          not null,
    fee_xaf                  bigint       not null,
    total_xaf                bigint       not null,
    status                   varchar(30)  not null,
    status_reason            text         null,
    refund_required          boolean      not null default false,
    payout_method            varchar(20)  not null,
    beneficiary_full_name    varchar(150) not null,
    beneficiary_phone        varchar(16)  not null,
    beneficiary_country      char(2)      not null,
    payout_details           jsonb        not null,
    idempotency_key          varchar(64)  null,
    idempotency_request_hash char(64)     null,
    paid_at                  timestamptz  null,
    created_at               timestamptz  not null,
    updated_at               timestamptz  not null,
    version                  bigint       not null default 0,
    constraint uq_transfer_reference unique (reference),
    constraint uq_transfer_idempotency unique (sender_user_id, idempotency_key),
    constraint ck_transfer_amount check (amount_xaf > 0),
    constraint ck_transfer_fee check (fee_xaf >= 0 and fee_rate_bp >= 0),
    constraint ck_transfer_total check (total_xaf = amount_xaf + fee_xaf),
    constraint ck_transfer_countries check (origin_country <> destination_country),
    constraint ck_transfer_beneficiary_country check (beneficiary_country = destination_country),
    constraint ck_transfer_status check (status in ('PENDING_DEPOSIT', 'PROOF_SUBMITTED', 'DEPOSIT_TO_COMPLETE',
        'DEPOSIT_CONFIRMED', 'PROCESSING', 'PAID', 'CANCELLED', 'REJECTED')),
    constraint ck_transfer_payout_method check (payout_method in ('BANK_TRANSFER', 'CASH_PICKUP', 'MOBILE_MONEY'))
);

create index ix_transfer_sender on transfer (sender_user_id, created_at);
create index ix_transfer_status on transfer (status, created_at);

create table deposit_proof (
    id                       uuid primary key,
    transfer_id              uuid         not null references transfer (id),
    stored_file_id           uuid         not null references stored_file (id),
    collection_point_id      uuid         null references collection_point (id),
    declared_reference       varchar(100) null,
    deposit_date             date         not null,
    status                   varchar(20)  not null,
    refusal_reason           text         null,
    reviewed_by              uuid         null references app_user (id),
    reviewed_at              timestamptz  null,
    submitted_at             timestamptz  not null,
    idempotency_key          varchar(64)  null,
    idempotency_request_hash char(64)     null,
    constraint uq_deposit_proof_stored_file unique (stored_file_id),
    constraint uq_deposit_proof_idempotency unique (transfer_id, idempotency_key),
    constraint ck_deposit_proof_status check (status in ('SUBMITTED', 'ACCEPTED', 'REFUSED'))
);

-- Un seul justificatif en attente par transfert.
create unique index uq_deposit_proof_pending on deposit_proof (transfer_id) where status = 'SUBMITTED';
-- File « Dépôts à vérifier », triée par date d'envoi du justificatif.
create index ix_deposit_proof_queue on deposit_proof (status, submitted_at);

create table transfer_event (
    id            bigint generated always as identity primary key,
    transfer_id   uuid        not null references transfer (id),
    type          varchar(20) not null,
    from_status   varchar(30) null,
    to_status     varchar(30) null,
    actor_user_id uuid        null references app_user (id),
    message       text        null,
    visibility    varchar(10) not null,
    created_at    timestamptz not null,
    constraint ck_transfer_event_type check (type in ('CREATED', 'STATUS_CHANGED', 'PROOF_SUBMITTED',
        'PROOF_ACCEPTED', 'PROOF_REFUSED', 'NOTE')),
    constraint ck_transfer_event_visibility check (visibility in ('CLIENT', 'INTERNAL'))
);

create index ix_transfer_event_transfer on transfer_event (transfer_id, id);
