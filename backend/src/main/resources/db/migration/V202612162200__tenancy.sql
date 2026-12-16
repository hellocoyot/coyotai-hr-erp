-- Who is asking. Unset means NULL, which matches no row.
create function current_tenant_id() returns uuid language sql stable
    return nullif(current_setting('app.tenant_id', true), '')::uuid;
create function current_app_user_id() returns uuid language sql stable
    return nullif(current_setting('app.user_id', true), '')::uuid;

create table tenants (
    id         uuid primary key,
    name       varchar(200) not null,
    status     varchar(20)  not null check (status in ('ACTIVE', 'SUSPENDED', 'CLOSED')),
    created_at timestamptz  not null,
    created_by uuid,
    updated_at timestamptz  not null,
    updated_by uuid,
    version    bigint       not null
);

create table memberships (
    id            uuid primary key,
    tenant_id     uuid        not null references tenants (id),
    user_id       uuid        not null references users (id),
    company_admin boolean     not null,
    status        varchar(20) not null check (status in ('ACTIVE', 'INACTIVE')),
    created_at    timestamptz not null,
    created_by    uuid,
    updated_at    timestamptz not null,
    updated_by    uuid,
    version       bigint      not null,
    unique (tenant_id, user_id)
);
create index memberships_user_idx on memberships (user_id);

alter table memberships enable row level security;
alter table memberships force row level security;
create policy memberships_read on memberships for select
    using (tenant_id = current_tenant_id() or user_id = current_app_user_id());
create policy memberships_insert on memberships for insert
    with check (tenant_id = current_tenant_id());
create policy memberships_update on memberships for update
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());
create policy memberships_delete on memberships for delete
    using (tenant_id = current_tenant_id());

alter table tenants enable row level security;
alter table tenants force row level security;
create policy tenants_read on tenants for select
    using (id = current_tenant_id() or exists (
        select 1 from memberships m where m.tenant_id = tenants.id and m.user_id = current_app_user_id()));
create policy tenants_insert on tenants for insert with check (id = current_tenant_id());
create policy tenants_update on tenants for update
    using (id = current_tenant_id()) with check (id = current_tenant_id());

-- Companies are closed, never deleted, by the running app.
revoke delete on tenants from hr_app;
