-- Step 1.9: company announcements (with an optional file) and who has read them.

create table announcements (
    id         uuid          primary key,
    tenant_id  uuid          not null references tenants (id),
    title      varchar(200)  not null,
    body       varchar(4000) not null,
    -- Who it is for: everyone, or one legal company, branch or department.
    scope_type varchar(12)   not null check (scope_type in ('COMPANY', 'LEGAL_ENTITY', 'BRANCH', 'DEPARTMENT')),
    scope_id   uuid,
    expires_on date,
    file_id    uuid references stored_files (id),
    file_name  varchar(255),
    active     boolean       not null default true,
    created_at timestamptz   not null,
    created_by uuid,
    updated_at timestamptz   not null,
    updated_by uuid,
    version    bigint        not null,
    check ((scope_type = 'COMPANY') = (scope_id is null)),
    check ((file_id is null) = (file_name is null))
);
create index announcements_company on announcements (tenant_id, active, created_at desc);

create table announcement_reads (
    id              uuid        primary key,
    tenant_id       uuid        not null references tenants (id),
    announcement_id uuid        not null references announcements (id),
    employee_id     uuid        not null references employees (id),
    read_at         timestamptz not null,
    unique (tenant_id, announcement_id, employee_id)
);
create index announcement_reads_employee on announcement_reads (tenant_id, employee_id);

alter table announcements enable row level security;
alter table announcements force row level security;
create policy announcements_company on announcements
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());

alter table announcement_reads enable row level security;
alter table announcement_reads force row level security;
create policy announcement_reads_company on announcement_reads
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());
