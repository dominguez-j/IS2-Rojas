alter table users add column user_id_uuid UUID;
alter table users add column updated_by_uuid UUID;
alter table users add column deleted_by_uuid UUID;

alter table users drop constraint fk_user_updated_by;
alter table users drop constraint fk_user_deleted_by;

update users set user_id_uuid = uuidv7();
alter table users alter column user_id_uuid set not null;

update users u
set deleted_by_uuid = deleted_user.user_id_uuid
    from users deleted_user
where u.deleted_by = deleted_user.user_id;

update users u
set updated_by_uuid = updated_user.user_id_uuid
    from users updated_user
where u.updated_by = updated_user.user_id;

alter table users drop constraint users_pkey;
alter table users drop column user_id;
alter table users add primary key (user_id_uuid);
alter table users rename column user_id_uuid to user_id;

alter table users drop column updated_by;
alter table users rename column updated_by_uuid to updated_by;
alter table users add constraint fk_user_updated_by foreign key (updated_by) references users (user_id);

alter table users drop column deleted_by;
alter table users rename column deleted_by_uuid to deleted_by;
alter table users add constraint fk_user_deleted_by foreign key (deleted_by) references users (user_id);

alter table users drop constraint users_username_key;

create unique index users_username_key on users (LOWER(username));