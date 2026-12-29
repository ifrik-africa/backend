-- Guichet de l'agent (ADR 0006) : fiche client, KYC contrôlé au guichet, demande de transfert imprimée,
-- et habilitations données par IFRIK aux agences.

-- Un client créé au guichet n'a pas de compte en ligne : ni e-mail de connexion, ni identité dans Keycloak.
alter table app_user alter column email drop not null;
alter table app_user add constraint ck_app_user_email_required check (email is not null or role = 'CLIENT');

create table agency_permission (
    agency_id  uuid        not null references agency (id) on delete cascade,
    permission varchar(30) not null,
    primary key (agency_id, permission),
    constraint ck_agency_permission check (permission in ('KYC_APPROVAL', 'CASH_COLLECTION'))
);

-- Les agents déjà en service encaissaient des transferts : ils gardent ce droit. Les suivants le reçoivent d'IFRIK.
insert into agency_permission (agency_id, permission) select id, 'CASH_COLLECTION' from agency where type = 'AGENT';

-- Contrôle d'identité au guichet : quelle agence tient le dossier, qui a vu la pièce, quand, avec quelle remarque.
alter table kyc_file add column counter_agency_id uuid null references agency (id);
alter table kyc_file add column counter_agency_label varchar(200) null;
alter table kyc_file add column checked_by uuid null references app_user (id);
alter table kyc_file add column checked_at timestamptz null;
alter table kyc_file add column check_note text null;
alter table kyc_file add constraint ck_kyc_file_check
    check ((checked_by is null) = (checked_at is null) and (checked_at is null or counter_agency_id is not null));

create index ix_kyc_file_counter_agency on kyc_file (counter_agency_id, status, submitted_at);
create index ix_kyc_file_id_number on kyc_file (upper(id_number));

-- Demande saisie au guichet : motif, agence qui l'a saisie, agence qui a encaissé et montant réellement reçu.
alter table transfer add column purpose varchar(200) null;
alter table transfer add column created_by_agency_id uuid null references agency (id);
alter table transfer add column collected_by_agency_id uuid null references agency (id);
alter table transfer add column received_xaf bigint null;
alter table transfer add constraint ck_transfer_counter_purpose
    check (created_by_agency_id is null or purpose is not null);
alter table transfer add constraint ck_transfer_received check (received_xaf is null or received_xaf > 0);

create index ix_transfer_created_by_agency on transfer (created_by_agency_id, created_at);
create index ix_transfer_collected_by_agency on transfer (collected_by_agency_id, created_at);

-- Chaque impression de la demande est tracée : la première est l'original, les suivantes des duplicatas.
alter table transfer_event drop constraint ck_transfer_event_type;
alter table transfer_event add constraint ck_transfer_event_type check (type in ('CREATED', 'STATUS_CHANGED',
    'PROOF_SUBMITTED', 'PROOF_ACCEPTED', 'PROOF_REFUSED', 'NOTE', 'FORM_PRINTED'));
