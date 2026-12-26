-- Step 2.6, rest of part 3: the optional holidays a person picked. Undoing switches the row off; a new pick uses it again.
create table optional_holiday_picks (
    id           uuid        primary key,
    tenant_id    uuid        not null references tenants (id),
    employee_id  uuid        not null references employees (id),
    holiday_date date        not null,
    active       boolean     not null,
    by_hr        boolean     not null,
    created_at   timestamptz not null,
    created_by   uuid,
    updated_at   timestamptz not null,
    updated_by   uuid,
    version      bigint      not null,
    unique (tenant_id, employee_id, holiday_date)
);
create index optional_holiday_picks_date on optional_holiday_picks (tenant_id, holiday_date) where active;
alter table optional_holiday_picks enable row level security;
alter table optional_holiday_picks force row level security;
create policy optional_holiday_picks_company on optional_holiday_picks
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());
