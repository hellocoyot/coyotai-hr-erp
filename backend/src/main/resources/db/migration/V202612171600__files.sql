-- Files kept in the file store. The bytes live in the store; this table is the company's list of them.
create table stored_files (
    id           uuid         primary key,
    tenant_id    uuid         not null references tenants (id),
    purpose      varchar(60)  not null,
    file_name    varchar(255) not null,
    content_type varchar(100) not null,
    size_bytes   bigint       not null,
    sha256       varchar(64)  not null,
    storage_key  varchar(300) not null,
    deleted_at   timestamptz,
    created_at   timestamptz  not null,
    created_by   uuid,
    updated_at   timestamptz  not null,
    updated_by   uuid,
    version      bigint       not null
);
create index stored_files_purpose on stored_files (tenant_id, purpose, created_at desc, id);
alter table stored_files enable row level security;
alter table stored_files force row level security;
create policy stored_files_company on stored_files
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());

alter table company_settings add column logo_file_id uuid references stored_files (id);
