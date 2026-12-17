-- The audit log: who changed what, when. Added only, never changed or removed.
create table audit_events (
    id            uuid         primary key,
    tenant_id     uuid         not null references tenants (id),
    at            timestamptz  not null,
    actor_user_id uuid,
    actor_email   varchar(254),
    action        varchar(20)  not null check (action in ('CREATE', 'UPDATE', 'DELETE', 'ACCESS')),
    entity_type   varchar(80)  not null,
    entity_id     uuid,
    summary       varchar(500),
    changes       jsonb,
    ip_address    varchar(64),
    user_agent    varchar(300)
);
create index audit_events_time on audit_events (tenant_id, at desc, id);
create index audit_events_entity on audit_events (tenant_id, entity_type, entity_id);

alter table audit_events enable row level security;
alter table audit_events force row level security;
create policy audit_events_read on audit_events for select
    using (tenant_id = current_tenant_id() or current_platform());
create policy audit_events_insert on audit_events for insert
    with check (tenant_id = current_tenant_id() or current_platform());
revoke update, delete on audit_events from hr_app;
