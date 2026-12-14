-- Module document : métadonnées des fichiers envoyés (le contenu est sur disque, via FileStorage).

create table stored_file (
    id            uuid primary key,
    owner_user_id uuid         not null references app_user (id),
    purpose       varchar(20)  not null,
    original_name varchar(255) not null,
    content_type  varchar(100) not null,
    size_bytes    bigint       not null,
    sha256        char(64)     not null,
    storage_key   varchar(100) not null,
    created_at    timestamptz  not null,
    constraint uq_stored_file_storage_key unique (storage_key),
    constraint ck_stored_file_purpose check (purpose in ('KYC_DOCUMENT', 'DEPOSIT_PROOF')),
    constraint ck_stored_file_size check (size_bytes > 0)
);

create index ix_stored_file_owner on stored_file (owner_user_id);
