-- Owner's rule: every setting that changes how a day is worked out counts from a date, so earlier days keep the old one.

-- Overtime rules from a date on. The first change also writes a base version (1900-01-01) with the rules before it.
create table attendance_rule_versions (
    id                           uuid         primary key,
    tenant_id                    uuid         not null references tenants (id),
    valid_from                   date         not null,
    overtime_min_minutes         integer      not null,
    overtime_daily_limit_minutes integer      not null,
    overtime_needs_approval      boolean      not null,
    overtime_rate_working        numeric(4,2) not null,
    overtime_rate_off_day        numeric(4,2) not null,
    created_at                   timestamptz  not null,
    created_by                   uuid,
    updated_at                   timestamptz  not null,
    updated_by                   uuid,
    version                      bigint       not null,
    unique (tenant_id, valid_from)
);
alter table attendance_rule_versions enable row level security;
alter table attendance_rule_versions force row level security;
create policy attendance_rule_versions_company on attendance_rule_versions
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());

-- A branch's default shift from a date on. No shift means "no default from this date".
alter table location_default_shifts add column valid_from date not null default date '1900-01-01';
alter table location_default_shifts alter column shift_id drop not null;
alter table location_default_shifts drop constraint location_default_shifts_tenant_id_location_id_key;
alter table location_default_shifts add constraint location_default_shifts_from unique (tenant_id, location_id, valid_from);

-- The holiday calendar a branch follows in a year, from a date on. No calendar means "none from this date".
alter table location_holiday_calendars add column valid_from date not null default date '1900-01-01';
alter table location_holiday_calendars alter column calendar_id drop not null;
do $$
declare name text;
begin
    select conname into name from pg_constraint
    where conrelid = 'location_holiday_calendars'::regclass and contype = 'u';
    execute format('alter table location_holiday_calendars drop constraint %I', name);
end $$;
alter table location_holiday_calendars
    add constraint location_holiday_calendars_from unique (tenant_id, location_id, year, valid_from);
