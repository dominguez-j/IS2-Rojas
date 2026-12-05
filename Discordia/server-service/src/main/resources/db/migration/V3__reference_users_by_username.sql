BEGIN;

truncate servers cascade;

alter table servers add column owner_username VARCHAR(22);

alter table servers drop column owner_id;

COMMIT;