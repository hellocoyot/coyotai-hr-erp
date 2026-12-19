-- Step 1.8: the company policy library (files employees can read) and the files a policy had before it was replaced.

create table policies (
    id               uuid         primary key,
    tenant_id        uuid         not null references tenants (id),
    title            varchar(200) not null,
    note             varchar(500),
    -- Who sees it: everyone, or one legal company, branch or department.
    scope_type       varchar(12)  not null check (scope_type in ('COMPANY', 'LEGAL_ENTITY', 'BRANCH', 'DEPARTMENT')),
    scope_id         uuid,
    file_id          uuid         not null references stored_files (id),
    file_name        varchar(255) not null,
    file_uploaded_at timestamptz  not null,
    active           boolean      not null default true,
    created_at       timestamptz  not null,
    created_by       uuid,
    updated_at       timestamptz  not null,
    updated_by       uuid,
    version          bigint       not null,
    check ((scope_type = 'COMPANY') = (scope_id is null))
);
create index policies_company on policies (tenant_id, active, title);

create table policy_versions (
    id          uuid         primary key,
    tenant_id   uuid         not null references tenants (id),
    policy_id   uuid         not null references policies (id),
    file_id     uuid         not null references stored_files (id),
    file_name   varchar(255) not null,
    uploaded_at timestamptz  not null,
    replaced_at timestamptz  not null,
    replaced_by uuid
);
create index policy_versions_policy on policy_versions (tenant_id, policy_id, replaced_at desc);

alter table policies enable row level security;
alter table policies force row level security;
create policy policies_company on policies
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());

alter table policy_versions enable row level security;
alter table policy_versions force row level security;
create policy policy_versions_company on policy_versions
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());
