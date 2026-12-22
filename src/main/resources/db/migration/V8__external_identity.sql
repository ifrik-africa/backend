-- Keycloak garde les mots de passe et les sessions (ADR 0003). app_user.id est désormais le « sub » de ses jetons.
-- Les comptes créés avant cette migration n'existent pas dans Keycloak : la base de démonstration est à recréer.

drop table refresh_token;
alter table app_user drop column password_hash;

alter table app_user drop constraint ck_app_user_role;
alter table app_user add constraint ck_app_user_role
    check (role in ('CLIENT', 'OPERATOR', 'SUPER_PARTNER', 'AGENT', 'ADMIN'));
