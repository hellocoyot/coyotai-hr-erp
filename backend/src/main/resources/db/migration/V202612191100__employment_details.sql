-- Step 1.2: employment details. One row per period of a person's job, and one per period of agreed pay.

alter table employees add column date_of_joining date;

create table employee_jobs (
    id                  uuid        primary key,
    tenant_id           uuid        not null references tenants (id),
    employee_id         uuid        not null references employees (id),
    -- The first day this row applies. valid_to is the last day (empty for the latest row).
    valid_from          date        not null,
    valid_to            date,
    check (valid_to is null or valid_to >= valid_from),
    designation_id      uuid        not null,
    department_id       uuid        not null,
    location_id         uuid        not null,
    -- Taken from the branch, kept here so "limit a role to a legal entity" is a plain lookup.
    legal_entity_id     uuid        not null,
    employment_type_id  uuid        not null,
    employment_status   varchar(20) not null check (employment_status in ('ACTIVE', 'ON_NOTICE', 'EXITED')),
    category_id         uuid,
    grade_id            uuid,
    reporting_manager_id uuid       references employees (id),
    probation_months    integer     check (probation_months between 0 and 60),
    confirmation_date   date,
    contract_end_date   date,
    notice_period_days  integer     check (notice_period_days between 0 and 365),
    created_at          timestamptz not null,
    created_by          uuid,
    updated_at          timestamptz not null,
    updated_by          uuid,
    version             bigint      not null,
    foreign key (tenant_id, designation_id) references designations (tenant_id, id),
    foreign key (tenant_id, department_id) references departments (tenant_id, id),
    foreign key (tenant_id, location_id) references locations (tenant_id, id),
    foreign key (tenant_id, legal_entity_id) references legal_entities (tenant_id, id),
    foreign key (tenant_id, employment_type_id) references employment_types (tenant_id, id),
    foreign key (tenant_id, category_id) references employee_categories (tenant_id, id),
    foreign key (tenant_id, grade_id) references grades (tenant_id, id)
);
create unique index employee_jobs_start on employee_jobs (tenant_id, employee_id, valid_from);
-- Only one row is open-ended (the latest one).
create unique index employee_jobs_open on employee_jobs (tenant_id, employee_id) where valid_to is null;
create index employee_jobs_manager on employee_jobs (tenant_id, reporting_manager_id);
create index employee_jobs_department on employee_jobs (tenant_id, department_id);
create index employee_jobs_location on employee_jobs (tenant_id, location_id);
create index employee_jobs_legal_entity on employee_jobs (tenant_id, legal_entity_id);

-- Agreed pay. The amount is encrypted (it is sensitive); payroll in Phase 3 reads it back as a decimal.
create table employee_pay (
    id                  uuid        primary key,
    tenant_id           uuid        not null references tenants (id),
    employee_id         uuid        not null references employees (id),
    valid_from          date        not null,
    valid_to            date,
    check (valid_to is null or valid_to >= valid_from),
    annual_ctc_encrypted text       not null,
    currency            varchar(3)  not null,
    created_at          timestamptz not null,
    created_by          uuid,
    updated_at          timestamptz not null,
    updated_by          uuid,
    version             bigint      not null
);
create unique index employee_pay_start on employee_pay (tenant_id, employee_id, valid_from);
create unique index employee_pay_open on employee_pay (tenant_id, employee_id) where valid_to is null;

alter table employee_jobs enable row level security;
alter table employee_jobs force row level security;
create policy employee_jobs_company on employee_jobs
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());

alter table employee_pay enable row level security;
alter table employee_pay force row level security;
create policy employee_pay_company on employee_pay
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());
