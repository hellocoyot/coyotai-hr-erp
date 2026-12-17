-- Platform console: plans, module switches, support access and the platform record.

-- True only inside a transaction opened by the platform module (see TenantTransactionManager).
create function current_platform() returns boolean language sql stable
    return coalesce(current_setting('app.platform', true) = 'on', false);

-- The product's modules, as numbered in the requirements document. Plans and companies switch them on and off.
create table platform_modules (
    code       varchar(40) primary key,
    sort_order int         not null
);
insert into platform_modules (code, sort_order) values
    ('dashboard', 1), ('employees', 2), ('recruitment', 3), ('onboarding', 4), ('attendance', 5),
    ('leave', 6), ('payroll', 7), ('performance', 8), ('discipline', 9), ('training', 10),
    ('engagement', 11), ('assets', 12), ('documents', 13), ('transfers', 14), ('grievances', 15),
    ('exit', 16), ('policies', 17), ('letters', 18), ('reports', 19), ('self_service', 20);

create table plans (
    id             uuid         primary key,
    name           varchar(100) not null,
    employee_limit int check (employee_limit is null or employee_limit > 0),
    active         boolean      not null default true,
    created_at     timestamptz  not null,
    created_by     uuid,
    updated_at     timestamptz  not null,
    updated_by     uuid,
    version        bigint       not null
);
create unique index plans_name on plans (lower(name));

create table plan_modules (
    plan_id     uuid        not null references plans (id),
    module_code varchar(40) not null references platform_modules (code),
    primary key (plan_id, module_code)
);

-- The first plan: everything switched on, no limit.
insert into plans (id, name, employee_limit, active, created_at, updated_at, version)
values ('00000000-0000-7000-8000-000000000001', 'Pilot (all modules)', null, true, now(), now(), 0);
insert into plan_modules (plan_id, module_code)
select '00000000-0000-7000-8000-000000000001', code from platform_modules;

alter table tenants add column plan_id uuid references plans (id);
alter table tenants add column employee_limit int check (employee_limit is null or employee_limit > 0);
alter table tenants no force row level security;
update tenants set plan_id = '00000000-0000-7000-8000-000000000001';
alter table tenants force row level security;
alter table tenants alter column plan_id set not null;
create unique index tenants_name on tenants (lower(name));

-- The platform may see and change every company; a company only its own.
create policy tenants_platform_read on tenants for select using (current_platform());
create policy tenants_platform_update on tenants for update using (current_platform()) with check (current_platform());
create policy memberships_platform_read on memberships for select using (current_platform());

-- Modules switched on or off for one company, on top of its plan.
create table tenant_modules (
    tenant_id   uuid        not null references tenants (id),
    module_code varchar(40) not null references platform_modules (code),
    enabled     boolean     not null,
    primary key (tenant_id, module_code)
);
alter table tenant_modules enable row level security;
alter table tenant_modules force row level security;
create policy tenant_modules_read on tenant_modules for select
    using (tenant_id = current_tenant_id() or current_platform());
create policy tenant_modules_insert on tenant_modules for insert with check (current_platform());
create policy tenant_modules_update on tenant_modules for update using (current_platform()) with check (current_platform());
create policy tenant_modules_delete on tenant_modules for delete using (current_platform());

-- Support staff looking inside a company ("view as"). The company can read these rows.
create table support_sessions (
    id            uuid        primary key,
    tenant_id     uuid        not null references tenants (id),
    actor_user_id uuid        not null references users (id),
    reason        text        not null,
    started_at    timestamptz not null,
    expires_at    timestamptz not null,
    ended_at      timestamptz
);
create index support_sessions_open on support_sessions (actor_user_id) where ended_at is null;
create index support_sessions_company on support_sessions (tenant_id, started_at);
alter table support_sessions enable row level security;
alter table support_sessions force row level security;
create policy support_sessions_read on support_sessions for select
    using (tenant_id = current_tenant_id() or current_platform());
create policy support_sessions_insert on support_sessions for insert with check (current_platform());
create policy support_sessions_update on support_sessions for update using (current_platform()) with check (current_platform());

-- Everything done in the platform area. Add-only; the audit log (step 0.8) takes over from here.
create table platform_events (
    id            uuid         primary key,
    at            timestamptz  not null,
    actor_user_id uuid         references users (id),
    action        varchar(60)  not null,
    tenant_id     uuid         references tenants (id),
    detail        text,
    reason        text
);
create index platform_events_at on platform_events (at desc);
alter table platform_events enable row level security;
alter table platform_events force row level security;
create policy platform_events_read on platform_events for select using (current_platform());
create policy platform_events_insert on platform_events for insert with check (current_platform());
revoke update, delete on platform_events from hr_app;
