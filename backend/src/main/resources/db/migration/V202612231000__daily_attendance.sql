-- Step 2.3: daily attendance. One calculated result per person per day, the company's overtime/alert settings, month
-- locks (per legal company), the alerts already sent, and dated versions of each shift's hours.

-- One row per company: overtime rules and alert timings. Overtime below the minimum is not counted; the daily limit
-- caps it. The two rates are stored for payroll (step 3.x); nothing is paid from here.
create table attendance_settings (
    id                          uuid         primary key,
    tenant_id                   uuid         not null references tenants (id),
    overtime_min_minutes        integer      not null default 30 check (overtime_min_minutes between 0 and 600),
    overtime_daily_limit_minutes integer     not null default 240 check (overtime_daily_limit_minutes between 30 and 960),
    overtime_needs_approval     boolean      not null default true,
    overtime_rate_working       numeric(4,2) not null default 1.50,
    overtime_rate_off_day       numeric(4,2) not null default 2.00,
    missing_in_alert_minutes    integer      not null default 30 check (missing_in_alert_minutes between 5 and 480),
    missing_out_alert_minutes   integer      not null default 60 check (missing_out_alert_minutes between 5 and 480),
    created_at                  timestamptz  not null,
    created_by                  uuid,
    updated_at                  timestamptz  not null,
    updated_by                  uuid,
    version                     bigint       not null,
    unique (tenant_id)
);

-- The calculated day. Can always be rebuilt from the punches, the shift and the calendar; kept so reports are fast
-- and so a locked month does not change.
create table attendance_days (
    id                  uuid        primary key,
    tenant_id           uuid        not null references tenants (id),
    employee_id         uuid        not null references employees (id),
    work_date           date        not null,
    location_id         uuid,
    shift_id            uuid,
    status              varchar(16) not null check (status in ('PRESENT', 'HALF_DAY', 'ABSENT', 'WEEKLY_OFF', 'HOLIDAY',
                                                               'MISSING_PUNCH', 'NO_SHIFT', 'NOT_EMPLOYED', 'IN_PROGRESS')),
    worked_minutes      integer     not null default 0,
    late_minutes        integer     not null default 0,
    early_minutes       integer     not null default 0,
    overtime_minutes    integer     not null default 0,
    overtime_status     varchar(10) not null default 'NONE' check (overtime_status in ('NONE', 'PENDING', 'APPROVED', 'REJECTED')),
    overtime_request_id uuid,
    worked_on_off_day   boolean     not null default false,
    first_in            timestamptz,
    last_out            timestamptz,
    calculated_at       timestamptz not null,
    created_at          timestamptz not null,
    created_by          uuid,
    updated_at          timestamptz not null,
    updated_by          uuid,
    version             bigint      not null,
    unique (tenant_id, employee_id, work_date)
);
create index attendance_days_day on attendance_days (tenant_id, work_date, status);
create index attendance_days_request on attendance_days (tenant_id, overtime_request_id) where overtime_request_id is not null;

-- A locked month of one legal company: no punch, shift or calendar change may touch its days. One row per month;
-- "locked" says whether it is locked now (the audit log keeps who locked and unlocked it, and why).
create table attendance_locks (
    id              uuid        primary key,
    tenant_id       uuid        not null references tenants (id),
    legal_entity_id uuid        not null,
    month_start     date        not null check (extract(day from month_start) = 1),
    locked          boolean     not null,
    reason          varchar(500),
    created_at      timestamptz not null,
    created_by      uuid,
    updated_at      timestamptz not null,
    updated_by      uuid,
    version         bigint      not null,
    unique (tenant_id, legal_entity_id, month_start)
);

-- Which alert was already sent to whom for which day, so the same alert is never sent twice.
create table attendance_alerts_sent (
    id          uuid        primary key,
    tenant_id   uuid        not null references tenants (id),
    employee_id uuid        not null references employees (id),
    work_date   date        not null,
    kind        varchar(12) not null check (kind in ('MISSING_IN', 'MISSING_OUT')),
    created_at  timestamptz not null,
    created_by  uuid,
    updated_at  timestamptz not null,
    updated_by  uuid,
    version     bigint      not null,
    unique (tenant_id, employee_id, work_date, kind)
);

-- The hours of a shift from a date on. The shifts row stays the current definition; the first dated change also
-- writes a "base" version (valid_from 1900-01-01) holding the hours before the change, so past days keep their hours.
create table shift_versions (
    id                 uuid        primary key,
    tenant_id          uuid        not null references tenants (id),
    shift_id           uuid        not null references shifts (id),
    valid_from         date        not null,
    flexible           boolean     not null,
    start_time         time        not null,
    end_time           time        not null,
    break_minutes      integer     not null,
    full_day_minutes   integer     not null,
    half_day_minutes   integer     not null,
    late_grace_minutes integer     not null,
    early_grace_minutes integer    not null,
    created_at         timestamptz not null,
    created_by         uuid,
    updated_at         timestamptz not null,
    updated_by         uuid,
    version            bigint      not null,
    unique (tenant_id, shift_id, valid_from)
);

do $$
declare t text;
begin
    foreach t in array array['attendance_settings', 'attendance_days', 'attendance_locks', 'attendance_alerts_sent', 'shift_versions']
    loop
        execute format('alter table %I enable row level security', t);
        execute format('alter table %I force row level security', t);
        execute format('create policy %I on %I using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id())',
                       t || '_company', t);
    end loop;
end $$;
