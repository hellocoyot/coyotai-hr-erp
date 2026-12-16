-- Reference data shared by all companies (read only for the app).
create table countries (
    code        char(2)      primary key,
    name        varchar(100) not null,
    currency    char(3)      not null,
    time_zone   varchar(60)  not null,
    fiscal_year_start_month smallint not null
);
insert into countries values
    ('IN', 'India', 'INR', 'Asia/Kolkata', 4),
    ('AE', 'United Arab Emirates', 'AED', 'Asia/Dubai', 1),
    ('SA', 'Saudi Arabia', 'SAR', 'Asia/Riyadh', 1),
    ('QA', 'Qatar', 'QAR', 'Asia/Qatar', 1),
    ('OM', 'Oman', 'OMR', 'Asia/Muscat', 1),
    ('KW', 'Kuwait', 'KWD', 'Asia/Kuwait', 4),
    ('BH', 'Bahrain', 'BHD', 'Asia/Bahrain', 1),
    ('SG', 'Singapore', 'SGD', 'Asia/Singapore', 1),
    ('MY', 'Malaysia', 'MYR', 'Asia/Kuala_Lumpur', 1),
    ('LK', 'Sri Lanka', 'LKR', 'Asia/Colombo', 4),
    ('GB', 'United Kingdom', 'GBP', 'Europe/London', 4),
    ('US', 'United States', 'USD', 'America/New_York', 1),
    ('CA', 'Canada', 'CAD', 'America/Toronto', 1),
    ('AU', 'Australia', 'AUD', 'Australia/Sydney', 7);

create table registration_types (
    country_code char(2)      not null references countries (code),
    code         varchar(30)  not null,
    label        varchar(100) not null,
    sort_order   smallint     not null,
    primary key (country_code, code)
);
insert into registration_types values
    ('IN', 'PAN', 'PAN (income tax)', 1),
    ('IN', 'TAN', 'TAN (tax deduction)', 2),
    ('IN', 'GSTIN', 'GSTIN (GST)', 3),
    ('IN', 'CIN', 'CIN (company registration)', 4),
    ('IN', 'PF_CODE', 'PF establishment code', 5),
    ('IN', 'ESI_CODE', 'ESI employer code', 6);

-- Entries a new company starts with.
create table default_list_items (
    kind       varchar(30)  not null,
    name       varchar(100) not null,
    sort_order smallint     not null,
    primary key (kind, name)
);
insert into default_list_items values
    ('employment_types', 'Permanent', 1), ('employment_types', 'Probation', 2),
    ('employment_types', 'Contract', 3), ('employment_types', 'Intern', 4),
    ('employment_types', 'Part-time', 5),
    ('employee_categories', 'Staff', 1), ('employee_categories', 'Worker', 2);

revoke insert, update, delete on countries, registration_types, default_list_items from hr_app;

create table legal_entities (
    id         uuid        primary key,
    tenant_id  uuid        not null references tenants (id),
    name       varchar(200) not null,
    country_code char(2)   not null references countries (code),
    currency   char(3)     not null,
    fiscal_year_start_month smallint not null check (fiscal_year_start_month between 1 and 12),
    language   varchar(10) not null,
    address    varchar(500),
    letterhead varchar(500),
    active     boolean     not null default true,
    created_at timestamptz not null,
    created_by uuid,
    updated_at timestamptz not null,
    updated_by uuid,
    version    bigint      not null,
    unique (tenant_id, id)
);
create unique index legal_entities_name on legal_entities (tenant_id, lower(name));

create table legal_entity_registrations (
    id              uuid        primary key,
    tenant_id       uuid        not null references tenants (id),
    legal_entity_id uuid        not null,
    type_code       varchar(30) not null,
    number          varchar(50) not null,
    unique (tenant_id, legal_entity_id, type_code),
    foreign key (tenant_id, legal_entity_id) references legal_entities (tenant_id, id)
);

create table locations (
    id         uuid        primary key,
    tenant_id  uuid        not null references tenants (id),
    name       varchar(200) not null,
    legal_entity_id uuid   not null,
    address    varchar(500),
    time_zone  varchar(60) not null,
    latitude   numeric(9, 6),
    longitude  numeric(9, 6),
    radius_m   integer     not null default 100 check (radius_m between 10 and 5000),
    check ((latitude is null) = (longitude is null)),
    active     boolean     not null default true,
    created_at timestamptz not null,
    created_by uuid,
    updated_at timestamptz not null,
    updated_by uuid,
    version    bigint      not null,
    unique (tenant_id, id),
    foreign key (tenant_id, legal_entity_id) references legal_entities (tenant_id, id)
);
create unique index locations_name on locations (tenant_id, lower(name));

create table location_weekly_offs (
    id          uuid        primary key,
    tenant_id   uuid        not null references tenants (id),
    location_id uuid        not null,
    day_of_week smallint    not null check (day_of_week between 1 and 7),
    weeks       varchar(9)  not null, -- weeks of the month, e.g. 1,2,3,4,5 or 2,4
    half_day    boolean     not null,
    unique (tenant_id, location_id, day_of_week, half_day),
    foreign key (tenant_id, location_id) references locations (tenant_id, id)
);

create table departments (
    id         uuid        primary key,
    tenant_id  uuid        not null references tenants (id),
    name       varchar(100) not null,
    parent_id  uuid,
    active     boolean     not null default true,
    created_at timestamptz not null,
    created_by uuid,
    updated_at timestamptz not null,
    updated_by uuid,
    version    bigint      not null,
    unique (tenant_id, id),
    foreign key (tenant_id, parent_id) references departments (tenant_id, id)
);
create unique index departments_name on departments (tenant_id, parent_id, lower(name)) nulls not distinct;

create table designations (
    id         uuid        primary key,
    tenant_id  uuid        not null references tenants (id),
    name       varchar(100) not null,
    sort_order integer      not null default 0,
    active     boolean     not null default true,
    created_at timestamptz not null,
    created_by uuid,
    updated_at timestamptz not null,
    updated_by uuid,
    version    bigint      not null,
    unique (tenant_id, id)
);
create unique index designations_name on designations (tenant_id, lower(name));

create table grades (
    id         uuid        primary key,
    tenant_id  uuid        not null references tenants (id),
    name       varchar(100) not null,
    sort_order integer      not null default 0,
    active     boolean     not null default true,
    created_at timestamptz not null,
    created_by uuid,
    updated_at timestamptz not null,
    updated_by uuid,
    version    bigint      not null,
    unique (tenant_id, id)
);
create unique index grades_name on grades (tenant_id, lower(name));

create table employee_categories (
    id         uuid        primary key,
    tenant_id  uuid        not null references tenants (id),
    name       varchar(100) not null,
    sort_order integer      not null default 0,
    active     boolean     not null default true,
    created_at timestamptz not null,
    created_by uuid,
    updated_at timestamptz not null,
    updated_by uuid,
    version    bigint      not null,
    unique (tenant_id, id)
);
create unique index employee_categories_name on employee_categories (tenant_id, lower(name));

create table employment_types (
    id         uuid        primary key,
    tenant_id  uuid        not null references tenants (id),
    name       varchar(100) not null,
    sort_order integer      not null default 0,
    active     boolean     not null default true,
    created_at timestamptz not null,
    created_by uuid,
    updated_at timestamptz not null,
    updated_by uuid,
    version    bigint      not null,
    unique (tenant_id, id)
);
create unique index employment_types_name on employment_types (tenant_id, lower(name));

-- Give companies that already exist the starting entries.
alter table tenants no force row level security;
insert into employment_types (id, tenant_id, name, sort_order, created_at, updated_at, version)
select uuidv7(), c.id, d.name, d.sort_order, now(), now(), 0
from tenants c cross join default_list_items d where d.kind = 'employment_types';
insert into employee_categories (id, tenant_id, name, sort_order, created_at, updated_at, version)
select uuidv7(), c.id, d.name, d.sort_order, now(), now(), 0
from tenants c cross join default_list_items d where d.kind = 'employee_categories';
alter table tenants force row level security;

alter table legal_entities enable row level security;
alter table legal_entities force row level security;
create policy legal_entities_company on legal_entities
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());
alter table legal_entity_registrations enable row level security;
alter table legal_entity_registrations force row level security;
create policy legal_entity_registrations_company on legal_entity_registrations
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());
alter table locations enable row level security;
alter table locations force row level security;
create policy locations_company on locations
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());
alter table location_weekly_offs enable row level security;
alter table location_weekly_offs force row level security;
create policy location_weekly_offs_company on location_weekly_offs
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());
alter table departments enable row level security;
alter table departments force row level security;
create policy departments_company on departments
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());
alter table designations enable row level security;
alter table designations force row level security;
create policy designations_company on designations
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());
alter table grades enable row level security;
alter table grades force row level security;
create policy grades_company on grades
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());
alter table employee_categories enable row level security;
alter table employee_categories force row level security;
create policy employee_categories_company on employee_categories
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());
alter table employment_types enable row level security;
alter table employment_types force row level security;
create policy employment_types_company on employment_types
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());
