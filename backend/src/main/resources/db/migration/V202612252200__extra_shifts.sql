-- Rules R1, R2 and R4 of docs/specs/working-time-plan.md section 9 (owner, 2026-12-25): extra shifts, the hours over the
-- overtime limit, and the long-duty warning. Every company chooses; the settings count from a date like the overtime
-- rules. Days before 2026-12-25 have none of them: the code sees to that.
alter table attendance_settings
    add column extra_shifts boolean not null default false,
    add column extra_shift_counts varchar(20) not null default 'OVERTIME'
        check (extra_shift_counts in ('OVERTIME', 'SECOND_SHIFT')),
    add column extra_shift_limited boolean not null default false,
    add column long_duty_minutes integer not null default 720 check (long_duty_minutes >= 0);
alter table attendance_rule_versions
    add column extra_shifts boolean not null default false,
    add column extra_shift_counts varchar(20) not null default 'OVERTIME'
        check (extra_shift_counts in ('OVERTIME', 'SECOND_SHIFT')),
    add column extra_shift_limited boolean not null default false,
    add column long_duty_minutes integer not null default 720 check (long_duty_minutes >= 0);

-- Overtime worked beyond the daily limit (shown, not counted), and the length of a duty longer than the company's
-- warning (0: none).
alter table attendance_days
    add column over_limit_minutes integer not null default 0,
    add column long_duty_minutes integer not null default 0;

-- One extra shift of one person, on the date it starts, with what the calculation found. Removed ones are kept.
create table extra_shifts (
    id                  uuid         primary key,
    tenant_id           uuid         not null references tenants (id),
    employee_id         uuid         not null references employees (id),
    work_date           date         not null,
    shift_id            uuid         not null references shifts (id),
    note                varchar(500),
    removed             boolean      not null default false,
    state               varchar(20)  not null default 'PLANNED'
        check (state in ('PLANNED', 'IN_PROGRESS', 'WORKED', 'NOT_WORKED', 'MISSING_PUNCH')),
    counts_as           varchar(20)  not null default 'OVERTIME' check (counts_as in ('OVERTIME', 'SECOND_SHIFT')),
    part                varchar(10)  not null default 'NONE' check (part in ('NONE', 'HALF', 'FULL')),
    worked_minutes      integer      not null default 0,
    overtime_minutes    integer      not null default 0,
    over_limit_minutes  integer      not null default 0,
    approval_status     varchar(10)  not null default 'NONE'
        check (approval_status in ('NONE', 'PENDING', 'APPROVED', 'REJECTED')),
    approval_request_id uuid,
    created_at          timestamptz  not null,
    created_by          uuid,
    updated_at          timestamptz  not null,
    updated_by          uuid,
    version             bigint       not null
);
create unique index extra_shifts_once on extra_shifts (tenant_id, employee_id, work_date, shift_id) where not removed;
create index extra_shifts_by_date on extra_shifts (tenant_id, work_date);
create index extra_shifts_request on extra_shifts (tenant_id, approval_request_id) where approval_request_id is not null;

alter table extra_shifts enable row level security;
alter table extra_shifts force row level security;
create policy extra_shifts_company on extra_shifts
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());
