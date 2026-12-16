alter table memberships add constraint memberships_tenant_id_id unique (tenant_id, id);

create table roles (
    id         uuid         primary key,
    tenant_id  uuid         not null references tenants (id),
    name       varchar(100) not null,
    active     boolean      not null default true,
    created_at timestamptz  not null,
    created_by uuid,
    updated_at timestamptz  not null,
    updated_by uuid,
    version    bigint       not null,
    unique (tenant_id, id)
);
create unique index roles_name on roles (tenant_id, lower(name));

create table role_permissions (
    id         uuid        primary key,
    tenant_id  uuid        not null references tenants (id),
    role_id    uuid        not null,
    permission varchar(60) not null,
    unique (tenant_id, role_id, permission),
    foreign key (tenant_id, role_id) references roles (tenant_id, id)
);

-- One row per role a member holds: either a built-in role or one of the company's own.
create table membership_roles (
    id            uuid        primary key,
    tenant_id     uuid        not null references tenants (id),
    membership_id uuid        not null,
    builtin       varchar(30),
    role_id       uuid,
    scope_type    varchar(20) not null check (scope_type in ('COMPANY', 'BRANCHES', 'LEGAL_ENTITIES', 'DEPARTMENTS')),
    scope_ids     text        not null,
    created_at    timestamptz not null,
    created_by    uuid,
    check ((builtin is null) <> (role_id is null)),
    unique (tenant_id, membership_id, builtin),
    unique (tenant_id, membership_id, role_id),
    foreign key (tenant_id, membership_id) references memberships (tenant_id, id),
    foreign key (tenant_id, role_id) references roles (tenant_id, id)
);

-- Carry the old company_admin flag over.
alter table memberships no force row level security;
insert into membership_roles (id, tenant_id, membership_id, builtin, scope_type, scope_ids, created_at)
select uuidv7(), tenant_id, id, 'COMPANY_ADMIN', 'COMPANY', '', now() from memberships where company_admin;
alter table memberships force row level security;
alter table memberships drop column company_admin;

alter table roles enable row level security;
alter table roles force row level security;
create policy roles_company on roles
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());
alter table role_permissions enable row level security;
alter table role_permissions force row level security;
create policy role_permissions_company on role_permissions
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());
alter table membership_roles enable row level security;
alter table membership_roles force row level security;
create policy membership_roles_company on membership_roles
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());
