-- Step 2.5: leave types and leave policies. Rules only: applying, approvals and balances come in step 2.6.

-- Reference data shared by all companies (read only for the app).
-- The kinds of leave every company starts with. Annual leave starts switched off: in India Earned leave covers it.
create table leave_starting_types (
    code       varchar(20)  primary key,
    name       varchar(100) not null,
    short_code varchar(10)  not null,
    kind       varchar(20)  not null,
    paid       boolean      not null,
    active     boolean      not null,
    sort_order smallint     not null
);
insert into leave_starting_types values
    ('CASUAL', 'Casual leave', 'CL', 'STANDARD', true, true, 1),
    ('SICK', 'Sick leave', 'SL', 'STANDARD', true, true, 2),
    ('EARNED', 'Earned leave', 'EL', 'STANDARD', true, true, 3),
    ('ANNUAL', 'Annual leave', 'AL', 'STANDARD', true, false, 4),
    ('MATERNITY', 'Maternity leave', 'ML', 'STANDARD', true, true, 5),
    ('PATERNITY', 'Paternity leave', 'PL', 'STANDARD', true, true, 6),
    ('LOSS_OF_PAY', 'Loss of pay', 'LOP', 'LOSS_OF_PAY', false, true, 7),
    ('COMP_OFF', 'Compensatory off', 'CO', 'COMP_OFF', true, true, 8);

-- A ready-made set of rules for a country. It is copied into a policy, so a later change here never alters one.
-- These are starting values (SAMPLE), not legal advice: HR confirms them for their state.
create table leave_template_rules (
    country_code          char(2)      not null references countries (code),
    type_code             varchar(20)  not null references leave_starting_types (code),
    effective_from        date         not null,
    effective_to          date,
    credit                varchar(20)  not null,
    days                  numeric(5,1),
    usable                varchar(20)  not null default 'FIRST_DAY',
    usable_months         smallint,
    gender                varchar(10),
    min_days              numeric(5,1) not null default 1,
    max_days              numeric(5,1),
    half_days             boolean      not null default false,
    notice_days           smallint     not null default 0,
    late_days             smallint     not null default 0,
    offs_count            boolean      not null default false,
    document_after_days   smallint,
    below_zero_days       numeric(5,1) not null default 0,
    carry_days            numeric(5,1) not null default 0,
    carry_months          smallint,
    encash_rest           boolean      not null default false,
    encash_limit          numeric(5,1),
    encash_on_exit        boolean      not null default false,
    comp_off_valid_days   smallint,
    primary key (country_code, type_code, effective_from)
);
insert into leave_template_rules (country_code, type_code, effective_from, credit, days, usable, usable_months, gender,
    min_days, max_days, half_days, notice_days, late_days, offs_count, document_after_days, carry_days, encash_rest,
    encash_on_exit, comp_off_valid_days) values
    ('IN', 'CASUAL', '1900-01-01', 'MONTHLY', 12, 'FIRST_DAY', null, null, 0.5, 3, true, 0, 0, false, null, 0, false, false, null),
    ('IN', 'SICK', '1900-01-01', 'YEARLY', 12, 'FIRST_DAY', null, null, 0.5, null, true, 0, 7, false, 2, 0, false, false, null),
    ('IN', 'EARNED', '1900-01-01', 'MONTHLY', 18, 'AFTER_MONTHS', 6, null, 0.5, null, true, 7, 0, false, null, 30, true, true, null),
    ('IN', 'MATERNITY', '1900-01-01', 'PER_CASE', 182, 'FIRST_DAY', null, 'FEMALE', 1, null, false, 0, 0, true, null, 0, false, false, null),
    ('IN', 'PATERNITY', '1900-01-01', 'PER_CASE', 5, 'FIRST_DAY', null, 'MALE', 1, null, false, 0, 0, false, null, 0, false, false, null),
    ('IN', 'COMP_OFF', '1900-01-01', 'WORKED', null, 'FIRST_DAY', null, null, 0.5, null, true, 0, 0, false, null, 0, false, false, 60);
revoke insert, update, delete on leave_starting_types, leave_template_rules from hr_app;

-- A company's kinds of leave. Switched off, never deleted. starting_code links a type to the country templates.
create table leave_types (
    id            uuid         primary key,
    tenant_id     uuid         not null references tenants (id),
    name          varchar(100) not null,
    short_code    varchar(10)  not null,
    kind          varchar(20)  not null check (kind in ('STANDARD', 'LOSS_OF_PAY', 'COMP_OFF')),
    paid          boolean      not null,
    starting_code varchar(20),
    sort_order    smallint     not null default 100,
    active        boolean      not null default true,
    created_at    timestamptz  not null,
    created_by    uuid,
    updated_at    timestamptz  not null,
    updated_by    uuid,
    version       bigint       not null,
    unique (tenant_id, id)
);
create unique index leave_types_name on leave_types (tenant_id, lower(name));
create unique index leave_types_code on leave_types (tenant_id, lower(short_code));

-- The first month of the leave year of a legal company, from a date. No row: January.
create table leave_years (
    id              uuid        primary key,
    tenant_id       uuid        not null references tenants (id),
    legal_entity_id uuid        not null,
    valid_from      date        not null,
    start_month     smallint    not null check (start_month between 1 and 12),
    created_at      timestamptz not null,
    created_by      uuid,
    updated_at      timestamptz not null,
    updated_by      uuid,
    version         bigint      not null,
    unique (tenant_id, legal_entity_id, valid_from),
    foreign key (tenant_id, legal_entity_id) references legal_entities (tenant_id, id)
);

-- How the joining month earns leave, for people who join from a date. No row: joined by the 15th.
create table leave_joiner_rules (
    id              uuid        primary key,
    tenant_id       uuid        not null references tenants (id),
    legal_entity_id uuid        not null,
    valid_from      date        not null,
    rule            varchar(20) not null check (rule in ('BY_15TH', 'FULL_MONTH', 'EXACT_DAYS')),
    created_at      timestamptz not null,
    created_by      uuid,
    updated_at      timestamptz not null,
    updated_by      uuid,
    version         bigint      not null,
    unique (tenant_id, legal_entity_id, valid_from),
    foreign key (tenant_id, legal_entity_id) references legal_entities (tenant_id, id)
);

create table leave_policies (
    id              uuid         primary key,
    tenant_id       uuid         not null references tenants (id),
    name            varchar(100) not null,
    legal_entity_id uuid         not null,
    sample          boolean      not null default false,
    created_at      timestamptz  not null,
    created_by      uuid,
    updated_at      timestamptz  not null,
    updated_by      uuid,
    version         bigint       not null,
    unique (tenant_id, id),
    foreign key (tenant_id, legal_entity_id) references legal_entities (tenant_id, id)
);
create unique index leave_policies_name on leave_policies (tenant_id, lower(name));

-- Who a policy is for, from a date: ids separated by commas, empty for everyone. Not active: the policy is off.
create table leave_policy_people (
    id                  uuid        primary key,
    tenant_id           uuid        not null references tenants (id),
    policy_id           uuid        not null,
    valid_from          date        not null,
    active              boolean     not null,
    branch_ids          text        not null default '',
    employment_type_ids text        not null default '',
    category_ids        text        not null default '',
    grade_ids           text        not null default '',
    created_at          timestamptz not null,
    created_by          uuid,
    updated_at          timestamptz not null,
    updated_by          uuid,
    version             bigint      not null,
    unique (tenant_id, policy_id, valid_from),
    foreign key (tenant_id, policy_id) references leave_policies (tenant_id, id)
);

-- The order in which a legal company's policies are tried, from a date: policy ids separated by commas. Policies that
-- are not in the list come after it, oldest first.
create table leave_policy_orders (
    id              uuid        primary key,
    tenant_id       uuid        not null references tenants (id),
    legal_entity_id uuid        not null,
    valid_from      date        not null,
    policy_ids      text        not null,
    created_at      timestamptz not null,
    created_by      uuid,
    updated_at      timestamptz not null,
    updated_by      uuid,
    version         bigint      not null,
    unique (tenant_id, legal_entity_id, valid_from),
    foreign key (tenant_id, legal_entity_id) references legal_entities (tenant_id, id)
);

-- The rules of one kind of leave in a policy, from a date. Not included: the policy does not give it from that date.
create table leave_policy_rules (
    id                  uuid         primary key,
    tenant_id           uuid         not null references tenants (id),
    policy_id           uuid         not null,
    leave_type_id       uuid         not null,
    valid_from          date         not null,
    included            boolean      not null,
    credit              varchar(20)  not null check (credit in ('MONTHLY', 'QUARTERLY', 'YEARLY', 'PER_CASE', 'WORKED')),
    days                numeric(5,1),
    usable              varchar(20)  not null check (usable in ('FIRST_DAY', 'AFTER_MONTHS', 'AFTER_CONFIRMATION')),
    usable_months       integer,
    gender              varchar(10)  check (gender in ('MALE', 'FEMALE')),
    min_days            numeric(5,1) not null,
    max_days            numeric(5,1),
    half_days           boolean      not null,
    notice_days         integer      not null,
    late_days           integer      not null,
    offs_count          boolean      not null,
    document_after_days integer,
    below_zero_days     numeric(5,1) not null,
    carry_days          numeric(5,1) not null,
    carry_months        integer,
    encash_rest         boolean      not null,
    encash_limit        numeric(5,1),
    encash_on_exit      boolean      not null,
    comp_off_valid_days integer,
    created_at          timestamptz  not null,
    created_by          uuid,
    updated_at          timestamptz  not null,
    updated_by          uuid,
    version             bigint       not null,
    unique (tenant_id, policy_id, leave_type_id, valid_from),
    foreign key (tenant_id, policy_id) references leave_policies (tenant_id, id),
    foreign key (tenant_id, leave_type_id) references leave_types (tenant_id, id)
);
create index leave_policy_rules_type on leave_policy_rules (tenant_id, leave_type_id);

-- Companies that already exist get the starting types too.
alter table tenants no force row level security;
insert into leave_types (id, tenant_id, name, short_code, kind, paid, starting_code, sort_order, active, created_at,
                         updated_at, version)
select uuidv7(), t.id, s.name, s.short_code, s.kind, s.paid, s.code, s.sort_order, s.active, now(), now(), 0
from tenants t cross join leave_starting_types s;
alter table tenants force row level security;

do $$
declare t text;
begin
    foreach t in array array['leave_types', 'leave_years', 'leave_joiner_rules', 'leave_policies', 'leave_policy_people',
                             'leave_policy_orders', 'leave_policy_rules']
    loop
        execute format('alter table %I enable row level security', t);
        execute format('alter table %I force row level security', t);
        execute format('create policy %I on %I using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id())',
                       t || '_company', t);
    end loop;
end $$;
