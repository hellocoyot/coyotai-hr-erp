-- Approval engine: the chain each company uses for each kind of request, the requests, and their history.
create table approval_chains (
    id         uuid        primary key,
    tenant_id  uuid        not null references tenants (id),
    type       varchar(60) not null,
    created_at timestamptz not null,
    created_by uuid,
    updated_at timestamptz not null,
    updated_by uuid,
    version    bigint      not null,
    unique (tenant_id, type)
);

create table approval_chain_steps (
    id              uuid        primary key,
    tenant_id       uuid        not null references tenants (id),
    chain_id        uuid        not null references approval_chains (id) on delete cascade,
    position        integer     not null,
    kind            varchar(30) not null,
    builtin         varchar(30),
    role_id         uuid,
    user_id         uuid,
    condition_field varchar(60),
    condition_op    varchar(10),
    condition_value varchar(100)
);
create index approval_chain_steps_chain on approval_chain_steps (tenant_id, chain_id);

create table approval_delegations (
    id           uuid        primary key,
    tenant_id    uuid        not null references tenants (id),
    from_user_id uuid        not null references users (id),
    to_user_id   uuid        not null references users (id),
    starts_on    date        not null,
    ends_on      date        not null,
    revoked_at   timestamptz,
    created_at   timestamptz not null,
    created_by   uuid,
    updated_at   timestamptz not null,
    updated_by   uuid,
    version      bigint      not null,
    check (ends_on >= starts_on),
    check (from_user_id <> to_user_id)
);
create index approval_delegations_to on approval_delegations (tenant_id, to_user_id);
create index approval_delegations_from on approval_delegations (tenant_id, from_user_id);

create table approval_requests (
    id           uuid          primary key,
    tenant_id    uuid          not null references tenants (id),
    type         varchar(60)   not null,
    title        varchar(200)  not null,
    summary      varchar(2000),
    requester_id uuid          not null references users (id),
    subject_ref  varchar(100),
    payload      jsonb         not null default '{}',
    status       varchar(20)   not null check (status in ('PENDING', 'APPROVED', 'REJECTED', 'SENT_BACK', 'CANCELLED')),
    round        integer       not null default 1,
    created_at   timestamptz   not null,
    updated_at   timestamptz   not null,
    finished_at  timestamptz,
    decided_by   uuid
);
create index approval_requests_requester on approval_requests (tenant_id, requester_id, created_at desc, id);
create index approval_requests_status on approval_requests (tenant_id, status, created_at desc);

create table approval_steps (
    id               uuid         primary key,
    tenant_id        uuid         not null references tenants (id),
    request_id       uuid         not null references approval_requests (id),
    round            integer      not null,
    position         integer      not null,
    kind             varchar(30)  not null,
    builtin          varchar(30),
    role_id          uuid,
    assignee_user_id uuid,
    any_admin        boolean      not null default false,
    resolve_note     varchar(60),
    status           varchar(20)  not null check (status in ('WAITING', 'PENDING', 'APPROVED', 'REJECTED', 'SKIPPED')),
    activated_at     timestamptz,
    acted_by         uuid,
    acted_at         timestamptz,
    note             varchar(2000),
    reminded_at      timestamptz,
    escalated_at     timestamptz,
    unique (request_id, round, position)
);
create index approval_steps_pending on approval_steps (tenant_id, status) where status = 'PENDING';
create index approval_steps_request on approval_steps (tenant_id, request_id);

create table approval_events (
    id         uuid        primary key,
    tenant_id  uuid        not null references tenants (id),
    request_id uuid        not null references approval_requests (id),
    step_id    uuid,
    at         timestamptz not null,
    actor_id   uuid,
    action     varchar(30) not null,
    note       varchar(2000)
);
create index approval_events_request on approval_events (tenant_id, request_id, at, id);

alter table approval_chains enable row level security;
alter table approval_chains force row level security;
create policy approval_chains_company on approval_chains
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());
alter table approval_chain_steps enable row level security;
alter table approval_chain_steps force row level security;
create policy approval_chain_steps_company on approval_chain_steps
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());
alter table approval_delegations enable row level security;
alter table approval_delegations force row level security;
create policy approval_delegations_company on approval_delegations
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());
alter table approval_requests enable row level security;
alter table approval_requests force row level security;
create policy approval_requests_company on approval_requests
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());
alter table approval_steps enable row level security;
alter table approval_steps force row level security;
create policy approval_steps_company on approval_steps
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());
alter table approval_events enable row level security;
alter table approval_events force row level security;
create policy approval_events_company on approval_events
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());

-- The history is added-only.
revoke update, delete on approval_events from hr_app;
