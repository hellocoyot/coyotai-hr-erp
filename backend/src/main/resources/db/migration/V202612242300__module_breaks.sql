-- When a module was off for a company, so that the days of the break stay empty when it is switched back on.
create table tenant_module_breaks (
    id          uuid        primary key,
    tenant_id   uuid        not null references tenants (id),
    module_code varchar(40) not null references platform_modules (code),
    off_at      timestamptz not null,
    on_at       timestamptz,
    check (on_at is null or on_at >= off_at)
);
create unique index tenant_module_breaks_open on tenant_module_breaks (tenant_id, module_code) where on_at is null;
create index tenant_module_breaks_company on tenant_module_breaks (tenant_id, module_code, off_at);
alter table tenant_module_breaks enable row level security;
alter table tenant_module_breaks force row level security;
create policy tenant_module_breaks_read on tenant_module_breaks for select
    using (tenant_id = current_tenant_id() or current_platform());
create policy tenant_module_breaks_insert on tenant_module_breaks for insert with check (current_platform());
create policy tenant_module_breaks_update on tenant_module_breaks for update
    using (current_platform()) with check (current_platform());

-- Employees is always on (owner, 2026-12-24): every other module needs the employee list.
insert into plan_modules (plan_id, module_code) select id, 'employees' from plans on conflict do nothing;

alter table tenants no force row level security;
alter table tenant_modules no force row level security;
alter table tenant_module_breaks no force row level security;
delete from tenant_modules where module_code = 'employees';
-- Modules that are off today: their break starts now.
insert into tenant_module_breaks (id, tenant_id, module_code, off_at)
select uuidv7(), t.id, m.code, now()
from tenants t cross join platform_modules m
left join tenant_modules x on x.tenant_id = t.id and x.module_code = m.code
where not coalesce(x.enabled,
        exists (select 1 from plan_modules pm where pm.plan_id = t.plan_id and pm.module_code = m.code));
alter table tenants force row level security;
alter table tenant_modules force row level security;
alter table tenant_module_breaks force row level security;
