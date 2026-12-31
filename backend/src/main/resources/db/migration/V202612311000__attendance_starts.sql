-- Step 2.3b: the day attendance starts for a legal company. Days before it stay empty. No row, or an empty date: no such day.
create table attendance_starts (
    id              uuid        primary key,
    tenant_id       uuid        not null references tenants (id),
    legal_entity_id uuid        not null,
    starts_on       date,
    created_at      timestamptz not null,
    created_by      uuid,
    updated_at      timestamptz not null,
    updated_by      uuid,
    version         bigint      not null,
    unique (tenant_id, legal_entity_id)
);
alter table attendance_starts enable row level security;
alter table attendance_starts force row level security;
create policy attendance_starts_company on attendance_starts
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());
