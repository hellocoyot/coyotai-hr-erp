-- One row of profile and settings per company. A company without a row uses the defaults in the application.
create table company_settings (
    id                   uuid         primary key,
    tenant_id            uuid         not null references tenants (id),
    display_name         varchar(200),
    contact_email        varchar(254),
    phone                varchar(40),
    website              varchar(200),
    date_format          varchar(20)  not null default 'DAY_MONTH_YEAR'
        check (date_format in ('DAY_MONTH_YEAR', 'MONTH_DAY_YEAR', 'YEAR_MONTH_DAY', 'DAY_MONTH_NAME_YEAR')),
    time_format          varchar(5)   not null default 'H12' check (time_format in ('H12', 'H24')),
    language             varchar(10)  not null default 'en',
    week_starts_on       varchar(10)  not null default 'MONDAY'
        check (week_starts_on in ('MONDAY', 'SUNDAY', 'SATURDAY')),
    employee_id_prefix   varchar(10)  not null default 'EMP',
    employee_id_digits   integer      not null default 4 check (employee_id_digits between 3 and 8),
    next_employee_number integer      not null default 1 check (next_employee_number >= 1),
    settings_saved       boolean      not null default false,
    checklist_hidden     boolean      not null default false,
    created_at           timestamptz  not null,
    created_by           uuid,
    updated_at           timestamptz  not null,
    updated_by           uuid,
    version              bigint       not null,
    unique (tenant_id)
);

alter table company_settings enable row level security;
alter table company_settings force row level security;
create policy company_settings_company on company_settings
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());
