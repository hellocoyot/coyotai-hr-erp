-- Step 1.7: the letter engine. Templates (with a kept history of versions), the letters made, the number counters,
-- and the signing details of each legal company.

create table letter_templates (
    id               uuid         primary key,
    tenant_id        uuid         not null references tenants (id),
    kind             varchar(30)  not null,
    name             varchar(120) not null,
    body             text         not null,
    template_version integer      not null,
    created_at       timestamptz  not null,
    created_by       uuid,
    updated_at       timestamptz  not null,
    updated_by       uuid,
    version          bigint       not null
);
create unique index letter_templates_kind on letter_templates (tenant_id, kind);

create table letter_template_versions (
    id           uuid         primary key,
    tenant_id    uuid         not null references tenants (id),
    template_id  uuid         not null references letter_templates (id),
    version_no   integer      not null,
    name         varchar(120) not null,
    body         text         not null,
    created_at   timestamptz  not null,
    created_by   uuid,
    updated_at   timestamptz  not null,
    updated_by   uuid,
    version      bigint       not null,
    unique (template_id, version_no)
);
create index letter_template_versions_template on letter_template_versions (tenant_id, template_id);

create table letters (
    id                  uuid         primary key,
    tenant_id           uuid         not null references tenants (id),
    employee_id         uuid         not null references employees (id),
    kind                varchar(30)  not null,
    reference           varchar(40)  not null,
    employee_name       varchar(200) not null,
    employee_number     varchar(40)  not null,
    issued_on           date         not null,
    template_version_no integer      not null,
    document_id         uuid         not null references employee_documents (id),
    file_id             uuid         not null references stored_files (id),
    emailed             boolean      not null default false,
    created_at          timestamptz  not null,
    created_by          uuid,
    updated_at          timestamptz  not null,
    updated_by          uuid,
    version             bigint       not null
);
create unique index letters_reference on letters (tenant_id, reference);
create index letters_employee on letters (tenant_id, employee_id, created_at desc);
create index letters_kind on letters (tenant_id, kind, created_at desc);

-- The last number handed out for each kind of letter in each year.
create table letter_counters (
    tenant_id   uuid        not null default current_tenant_id() references tenants (id),
    kind        varchar(30) not null,
    year        integer     not null,
    last_number integer     not null,
    primary key (tenant_id, kind, year)
);

create table letter_signing (
    id                uuid         primary key,
    tenant_id         uuid         not null references tenants (id),
    legal_entity_id   uuid         not null,
    signer_name       varchar(120),
    signer_title      varchar(120),
    signature_file_id uuid         references stored_files (id),
    stamp_file_id     uuid         references stored_files (id),
    created_at        timestamptz  not null,
    created_by        uuid,
    updated_at        timestamptz  not null,
    updated_by        uuid,
    version           bigint       not null,
    foreign key (tenant_id, legal_entity_id) references legal_entities (tenant_id, id)
);
create unique index letter_signing_entity on letter_signing (tenant_id, legal_entity_id);

alter table letter_templates enable row level security;
alter table letter_templates force row level security;
create policy letter_templates_company on letter_templates
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());

alter table letter_template_versions enable row level security;
alter table letter_template_versions force row level security;
create policy letter_template_versions_company on letter_template_versions
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());

alter table letters enable row level security;
alter table letters force row level security;
create policy letters_company on letters
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());

alter table letter_counters enable row level security;
alter table letter_counters force row level security;
create policy letter_counters_company on letter_counters
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());

alter table letter_signing enable row level security;
alter table letter_signing force row level security;
create policy letter_signing_company on letter_signing
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());
