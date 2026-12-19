-- Step 1.6: employee documents. Document types a company edits, the documents of each person (with their
-- previous files), and the reminders already sent.

create table document_types (
    id           uuid         primary key,
    tenant_id    uuid         not null references tenants (id),
    name         varchar(100) not null,
    has_expiry   boolean      not null default false,
    confidential boolean      not null default false,
    active       boolean      not null default true,
    sort_order   integer      not null default 0,
    created_at   timestamptz  not null,
    created_by   uuid,
    updated_at   timestamptz  not null,
    updated_by   uuid,
    version      bigint       not null
);
create unique index document_types_name on document_types (tenant_id, lower(name));

-- The employment types a document type is mandatory for.
create table document_type_mandatory (
    tenant_id          uuid not null default current_tenant_id() references tenants (id),
    document_type_id   uuid not null references document_types (id),
    employment_type_id uuid not null references employment_types (id),
    primary key (document_type_id, employment_type_id)
);
create index document_type_mandatory_type on document_type_mandatory (tenant_id, employment_type_id);

create table employee_documents (
    id               uuid         primary key,
    tenant_id        uuid         not null references tenants (id),
    employee_id      uuid         not null references employees (id),
    document_type_id uuid         not null references document_types (id),
    title            varchar(200),
    issue_date       date,
    expiry_date      date,
    remark           varchar(500),
    file_id          uuid         not null references stored_files (id),
    file_name        varchar(255) not null,
    file_uploaded_at timestamptz  not null,
    file_uploaded_by uuid,
    status           varchar(10)  not null check (status in ('PENDING', 'VERIFIED', 'REJECTED')),
    status_reason    varchar(300),
    status_by        uuid,
    status_at        timestamptz,
    active           boolean      not null default true,
    withdrawn_at     timestamptz,
    withdrawn_by     uuid,
    created_at       timestamptz  not null,
    created_by       uuid,
    updated_at       timestamptz  not null,
    updated_by       uuid,
    version          bigint       not null,
    check (expiry_date is null or issue_date is null or expiry_date >= issue_date)
);
create index employee_documents_person on employee_documents (tenant_id, employee_id, document_type_id);
create index employee_documents_expiry on employee_documents (tenant_id, expiry_date) where active and expiry_date is not null;

-- Files a document had before it was replaced.
create table employee_document_versions (
    id           uuid         primary key,
    tenant_id    uuid         not null references tenants (id),
    document_id  uuid         not null references employee_documents (id),
    file_id      uuid         not null references stored_files (id),
    file_name    varchar(255) not null,
    uploaded_at  timestamptz  not null,
    uploaded_by  uuid,
    replaced_at  timestamptz  not null,
    replaced_by  uuid
);
create index employee_document_versions_document on employee_document_versions (tenant_id, document_id, replaced_at desc);

-- Which expiry reminder was already sent for which expiry date, so none is sent twice.
create table employee_document_reminders (
    tenant_id   uuid        not null default current_tenant_id() references tenants (id),
    document_id uuid        not null references employee_documents (id),
    expiry_date date        not null,
    milestone   integer     not null check (milestone in (30, 7, 0)),
    sent_at     timestamptz not null,
    primary key (document_id, expiry_date, milestone)
);

-- The starting types of every existing company (new companies get them when they are created).
insert into document_types (id, tenant_id, name, has_expiry, confidential, sort_order, created_at, updated_at, version)
select uuidv7(), t.id, d.name, d.has_expiry, d.confidential, d.sort_order, now(), now(), 0
from tenants t
cross join (values
    ('Qualification certificates', true, false, 1),
    ('Identity documents', true, false, 2),
    ('Address proof', false, false, 3),
    ('Employment agreements', true, false, 4),
    ('Appointment letters', false, false, 5),
    ('Promotion letters', false, false, 6),
    ('Salary revision letters', false, false, 7),
    ('Warning letters', false, true, 8),
    ('Experience certificates', false, false, 9),
    ('Relieving letters', false, false, 10),
    ('Resignation letters', false, true, 11),
    ('Performance evaluation records', false, true, 12),
    ('Background verification records', true, true, 13),
    ('Employee policy acknowledgements', false, false, 14)
) as d (name, has_expiry, confidential, sort_order);

alter table document_types enable row level security;
alter table document_types force row level security;
create policy document_types_company on document_types
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());

alter table document_type_mandatory enable row level security;
alter table document_type_mandatory force row level security;
create policy document_type_mandatory_company on document_type_mandatory
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());

alter table employee_documents enable row level security;
alter table employee_documents force row level security;
create policy employee_documents_company on employee_documents
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());

alter table employee_document_versions enable row level security;
alter table employee_document_versions force row level security;
create policy employee_document_versions_company on employee_document_versions
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());

alter table employee_document_reminders enable row level security;
alter table employee_document_reminders force row level security;
create policy employee_document_reminders_company on employee_document_reminders
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());
