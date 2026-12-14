-- Module kyc : dossier de vérification d'identité, pièces, consentements et historique.
-- Les champs d'identité sont nullables (brouillon) : leur présence est vérifiée à la soumission.

create table kyc_file (
    id                uuid primary key,
    user_id           uuid         not null references app_user (id),
    status            varchar(30)  not null,
    profile_type      varchar(20)  not null default 'INDIVIDUAL',
    last_name         varchar(100) null,
    first_names       varchar(150) null,
    birth_date        date         null,
    nationality       char(2)      null,
    residence_country char(2)      null,
    phone             varchar(16)  null,
    email             varchar(254) null,
    address_line      varchar(200) null,
    city              varchar(100) null,
    id_type           varchar(10)  not null default 'CNI',
    id_number         varchar(50)  null,
    id_issue_date     date         null,
    id_expiry_date    date         null,
    status_reason     text         null,
    submitted_at      timestamptz  null,
    decided_at        timestamptz  null,
    decided_by        uuid         null references app_user (id),
    created_at        timestamptz  not null,
    updated_at        timestamptz  not null,
    version           bigint       not null default 0,
    constraint uq_kyc_file_user unique (user_id),
    constraint ck_kyc_file_status check (status in ('DRAFT', 'SUBMITTED', 'COMPLEMENT_REQUESTED', 'VALIDATED', 'REJECTED')),
    constraint ck_kyc_file_profile check (profile_type in ('INDIVIDUAL')),
    constraint ck_kyc_file_id_type check (id_type in ('CNI'))
);

-- File « KYC à traiter » : dossiers SUBMITTED, le plus ancien d'abord.
create index ix_kyc_file_queue on kyc_file (status, submitted_at);

create table kyc_document (
    id             uuid primary key,
    kyc_file_id    uuid        not null references kyc_file (id),
    side           varchar(5)  not null,
    stored_file_id uuid        not null references stored_file (id),
    uploaded_at    timestamptz not null,
    replaced_at    timestamptz null,
    constraint uq_kyc_document_stored_file unique (stored_file_id),
    constraint ck_kyc_document_side check (side in ('FRONT', 'BACK'))
);

-- Une seule pièce active par face.
create unique index uq_kyc_document_active_side on kyc_document (kyc_file_id, side) where replaced_at is null;

create table kyc_consent (
    id           uuid primary key,
    kyc_file_id  uuid        not null references kyc_file (id),
    code         varchar(50) not null,
    text_version varchar(20) not null,
    accepted_at  timestamptz not null,
    constraint uq_kyc_consent unique (kyc_file_id, code, text_version)
);

create table kyc_status_history (
    id            bigint generated always as identity primary key,
    kyc_file_id   uuid        not null references kyc_file (id),
    from_status   varchar(30) null,
    to_status     varchar(30) not null,
    actor_user_id uuid        null references app_user (id),
    reason        text        null,
    created_at    timestamptz not null
);

create index ix_kyc_status_history_file on kyc_status_history (kyc_file_id, id);
