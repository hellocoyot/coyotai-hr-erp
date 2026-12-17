-- Excel imports: each uploaded file is checked first (a batch), and applied only if every row is valid.
create table import_batches (
    id          uuid         primary key,
    tenant_id   uuid         not null references tenants (id),
    kind        varchar(60)  not null,
    file_id     uuid         not null references stored_files (id),
    file_name   varchar(255) not null,
    status      varchar(20)  not null check (status in ('CHECKED', 'APPLIED')),
    row_count   integer      not null,
    error_count integer      not null,
    note_count  integer      not null,
    issues      jsonb        not null default '[]',
    added_count integer,
    skipped_count integer,
    created_at  timestamptz  not null,
    created_by  uuid         not null references users (id),
    applied_at  timestamptz
);
create index import_batches_company on import_batches (tenant_id, created_at desc, id);
alter table import_batches enable row level security;
alter table import_batches force row level security;
create policy import_batches_company on import_batches
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());
