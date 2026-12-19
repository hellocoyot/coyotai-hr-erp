-- Step 1.3: a short reason on job and pay changes, and disciplinary / performance entries.

alter table employee_jobs add column reason varchar(200);
alter table employee_pay add column reason varchar(200);

create table employee_records (
    id                  uuid        primary key,
    tenant_id           uuid        not null references tenants (id),
    employee_id         uuid        not null references employees (id),
    kind                varchar(20) not null check (kind in ('DISCIPLINARY', 'PERFORMANCE')),
    record_date         date        not null,
    title               varchar(200) not null,
    -- Free text, locked like other sensitive values.
    details_encrypted   text,
    -- Performance only.
    review_period       varchar(100),
    rating              varchar(30) check (rating in ('OUTSTANDING', 'EXCEEDS', 'MEETS', 'NEEDS_IMPROVEMENT')),
    active              boolean     not null default true,
    withdrawn_at        timestamptz,
    withdrawn_by        uuid,
    created_at          timestamptz not null,
    created_by          uuid,
    updated_at          timestamptz not null,
    updated_by          uuid,
    version             bigint      not null
);
create index employee_records_person on employee_records (tenant_id, employee_id, kind, record_date desc);

alter table employee_records enable row level security;
alter table employee_records force row level security;
create policy employee_records_company on employee_records
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());
