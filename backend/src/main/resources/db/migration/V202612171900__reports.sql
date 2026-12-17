-- A person's saved reports: a report with their chosen filters and columns.
create table saved_reports (
    id          uuid         primary key,
    tenant_id   uuid         not null references tenants (id),
    user_id     uuid         not null references users (id),
    report_code varchar(60)  not null,
    name        varchar(100) not null,
    filters     jsonb        not null default '{}',
    columns     jsonb        not null default '[]',
    created_at  timestamptz  not null,
    unique (tenant_id, user_id, report_code, name)
);
alter table saved_reports enable row level security;
alter table saved_reports force row level security;
create policy saved_reports_company on saved_reports
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());
