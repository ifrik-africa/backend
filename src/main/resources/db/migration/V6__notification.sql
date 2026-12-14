-- Module notification : notifications in-app créées à partir des événements métier.

create table notification (
    id                uuid primary key,
    recipient_user_id uuid        not null references app_user (id),
    type              varchar(50) not null,
    params            jsonb       not null default '{}'::jsonb,
    event_id          uuid        not null,
    read_at           timestamptz null,
    created_at        timestamptz not null,
    constraint uq_notification_event unique (event_id, recipient_user_id)
);

create index ix_notification_recipient on notification (recipient_user_id, created_at);
