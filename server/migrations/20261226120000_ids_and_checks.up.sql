-- no-transaction
-- With foreign keys on, dropping a table cascades. The pragma does nothing inside a transaction.
pragma foreign_keys = off;

create temp table fk_guard (enabled integer check (enabled = 0));
insert into fk_guard select foreign_keys from pragma_foreign_keys;
drop table fk_guard;

begin immediate;

drop trigger trg_photos_insert_owner_check;
drop trigger trg_photos_update_owner_check;
drop trigger trg_folders_update_cascade_owner;

create table folders_new
(
    id         integer  not null primary key autoincrement,
    owner_id   text,
    name       text     not null,
    created_at datetime not null default current_timestamp,

    foreign key (owner_id) references users (id) on delete cascade,

    check (name not in ('', '.', '..') and name not like '%/%')
);

insert into folders_new (id, owner_id, name, created_at)
select id, owner_id, name, created_at from folders;

drop table folders;
alter table folders_new rename to folders;

create unique index idx_folders_owner_name on folders (coalesce(owner_id, ''), name);

create table photos_new
(
    id         integer  not null primary key autoincrement,
    user_id    text,
    name       text     not null,
    created_at datetime not null,
    file_size  integer  not null,
    trashed_on datetime,
    thumb_hash blob,
    folder_id  integer,

    foreign key (user_id) references users (id) on delete cascade,
    foreign key (folder_id) references folders (id) on delete set null,

    check (name != '' and name not like '%/%'),
    check (created_at glob '????-??-??T*Z'),
    check (trashed_on is null or trashed_on glob '????-??-??T*Z')
);

insert into photos_new (id, user_id, name, created_at, file_size, trashed_on, thumb_hash, folder_id)
select id, user_id, name, created_at, file_size, trashed_on, thumb_hash, folder_id from photos;

drop table photos;
alter table photos_new rename to photos;

create index idx_photos_user_created_at_desc on photos (user_id, created_at desc);
create index idx_photos_folder_created on photos (folder_id, created_at desc, id desc) where folder_id is not null;

create trigger trg_photos_insert_owner_check
before insert on photos
when new.folder_id is not null
begin
    select raise(abort, 'photos.user_id must match folder.owner_id')
    where (select owner_id is not new.user_id from folders where id = new.folder_id);
end;

create trigger trg_photos_update_owner_check
before update of folder_id, user_id on photos
when new.folder_id is not null
begin
    select raise(abort, 'photos.user_id must match folder.owner_id')
    where (select owner_id is not new.user_id from folders where id = new.folder_id);
end;

create trigger trg_folders_update_cascade_owner
after update of owner_id on folders
when old.owner_id is not new.owner_id
begin
    update photos set user_id = new.owner_id where folder_id = new.id;
end;

create table folder_permissions_new
(
    id          integer  not null primary key autoincrement,
    folder_id   integer  not null,
    grantee_id  text,
    token       text unique,
    can_upload  boolean  not null default false,
    can_delete  boolean  not null default false,
    created_at  datetime not null default current_timestamp,
    expires_at  datetime,

    foreign key (folder_id) references folders (id) on delete cascade,
    foreign key (grantee_id) references users (id) on delete cascade,

    check ((grantee_id is null) <> (token is null)),
    check (expires_at is null or datetime(expires_at) >= datetime(created_at))
);

insert into folder_permissions_new (id, folder_id, grantee_id, token, can_upload, can_delete, created_at, expires_at)
select id, folder_id, grantee_id, token, can_upload, can_delete, created_at, expires_at from folder_permissions;

drop table folder_permissions;
alter table folder_permissions_new rename to folder_permissions;

create index idx_folder_permissions_folder on folder_permissions (folder_id);
create index idx_folder_permissions_grantee on folder_permissions (grantee_id) where grantee_id is not null;
create unique index idx_folder_permissions_unique_grantee
    on folder_permissions (folder_id, grantee_id) where grantee_id is not null;

alter table photos_hash drop column created_at;

create temp table fk_guard (violations integer check (violations = 0));
insert into fk_guard select count(*) from pragma_foreign_key_check;
drop table fk_guard;

analyze folders;
analyze photos;
analyze folder_permissions;

commit;

pragma foreign_keys = on;
