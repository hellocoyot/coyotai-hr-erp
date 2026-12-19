-- Step 1.1: employees' personal details, ID numbers, bank accounts and company-defined custom fields.

-- ID number types by country (reference data shared by all companies; the app can only read it).
-- "pattern" is the shape a value must have after spaces and hyphens are removed and letters made capital.
create table identifier_types (
    country_code char(2)      not null references countries (code),
    code         varchar(30)  not null,
    label        varchar(100) not null,
    pattern      varchar(200) not null,
    hint         varchar(100) not null,
    sort_order   smallint     not null,
    primary key (country_code, code)
);
insert into identifier_types values
    ('IN', 'PAN', 'PAN (income tax)', '[A-Z]{5}[0-9]{4}[A-Z]', 'ABCDE1234F', 1),
    ('IN', 'AADHAAR', 'Aadhaar', '[0-9]{12}', '12 digits', 2),
    ('IN', 'UAN', 'UAN (provident fund)', '[0-9]{12}', '12 digits', 3),
    ('IN', 'PASSPORT', 'Passport', '[A-Z][0-9]{7}', 'A1234567', 4);
revoke insert, update, delete on identifier_types from hr_app;

create table employees (
    id                     uuid         primary key,
    tenant_id              uuid         not null references tenants (id),
    employee_number        varchar(30)  not null,
    -- First, middle and last name joined; kept by the application, used for search, sorting and the audit log.
    name                   varchar(320) not null,
    first_name             varchar(100) not null,
    middle_name            varchar(100),
    last_name              varchar(100) not null,
    date_of_birth          date         not null,
    gender                 varchar(20)  not null
        check (gender in ('MALE', 'FEMALE', 'OTHER', 'PREFER_NOT_TO_SAY')),
    contact_number         varchar(30)  not null,
    personal_email         varchar(254),
    work_email             varchar(254),
    photo_file_id          uuid,
    blood_group            varchar(5)
        check (blood_group in ('A+', 'A-', 'B+', 'B-', 'AB+', 'AB-', 'O+', 'O-')),
    nationality            varchar(60),
    marital_status         varchar(20)
        check (marital_status in ('SINGLE', 'MARRIED', 'DIVORCED', 'WIDOWED', 'PREFER_NOT_TO_SAY')),
    residential_address    varchar(500),
    permanent_address      varchar(500),
    emergency_contact_name         varchar(200),
    emergency_contact_relationship varchar(60),
    emergency_contact_phone        varchar(30),
    -- The sign-in account, once the person has been invited (used for self-service in step 1.8).
    user_id                uuid         references users (id),
    -- Values of the company's own fields, as JSON text: {"<field id>": "<value>"}.
    custom_values          text         not null default '{}',
    created_at             timestamptz  not null,
    created_by             uuid,
    updated_at             timestamptz  not null,
    updated_by             uuid,
    version                bigint       not null
);
create unique index employees_number on employees (tenant_id, employee_number);
create unique index employees_work_email on employees (tenant_id, lower(work_email)) where work_email is not null;
create unique index employees_user on employees (tenant_id, user_id) where user_id is not null;
create index employees_name on employees (tenant_id, lower(name));

-- One row per ID number. The value is encrypted; "value_index" is a keyed fingerprint used only to find
-- another person with the same number (a warning), without ever decrypting everyone.
create table employee_identifiers (
    id           uuid         primary key,
    tenant_id    uuid         not null references tenants (id),
    employee_id  uuid         not null references employees (id),
    country_code char(2)      not null,
    type_code    varchar(30)  not null,
    value_encrypted text      not null,
    value_index  varchar(64)  not null,
    created_at   timestamptz  not null,
    created_by   uuid,
    updated_at   timestamptz  not null,
    updated_by   uuid,
    version      bigint       not null,
    foreign key (country_code, type_code) references identifier_types (country_code, code)
);
create unique index employee_identifiers_type on employee_identifiers (tenant_id, employee_id, country_code, type_code);
create index employee_identifiers_lookup on employee_identifiers (tenant_id, country_code, type_code, value_index);

create table employee_bank_accounts (
    id               uuid         primary key,
    tenant_id        uuid         not null references tenants (id),
    employee_id      uuid         not null references employees (id),
    holder_name      varchar(200) not null,
    bank_name        varchar(200) not null,
    account_encrypted text        not null,
    ifsc             varchar(11),
    salary_account   boolean      not null default false,
    active           boolean      not null default true,
    created_at       timestamptz  not null,
    created_by       uuid,
    updated_at       timestamptz  not null,
    updated_by       uuid,
    version          bigint       not null
);
create index employee_bank_accounts_employee on employee_bank_accounts (tenant_id, employee_id);
-- At most one salary account per person among the active ones.
create unique index employee_bank_accounts_salary on employee_bank_accounts (tenant_id, employee_id)
    where salary_account and active;

create table custom_fields (
    id          uuid         primary key,
    tenant_id   uuid         not null references tenants (id),
    entity_type varchar(30)  not null check (entity_type in ('EMPLOYEE')),
    name        varchar(100) not null,
    field_type  varchar(20)  not null check (field_type in ('TEXT', 'NUMBER', 'DATE', 'DROPDOWN', 'YES_NO')),
    -- Choices of a dropdown, one per line.
    options     text,
    required    boolean      not null default false,
    active      boolean      not null default true,
    sort_order  integer      not null default 0,
    created_at  timestamptz  not null,
    created_by  uuid,
    updated_at  timestamptz  not null,
    updated_by  uuid,
    version     bigint       not null
);
create unique index custom_fields_name on custom_fields (tenant_id, entity_type, lower(name));

alter table employees enable row level security;
alter table employees force row level security;
create policy employees_company on employees
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());

alter table employee_identifiers enable row level security;
alter table employee_identifiers force row level security;
create policy employee_identifiers_company on employee_identifiers
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());

alter table employee_bank_accounts enable row level security;
alter table employee_bank_accounts force row level security;
create policy employee_bank_accounts_company on employee_bank_accounts
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());

alter table custom_fields enable row level security;
alter table custom_fields force row level security;
create policy custom_fields_company on custom_fields
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());
