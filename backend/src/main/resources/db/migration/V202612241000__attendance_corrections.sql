-- Step 2.4: corrections and regularizations asked for by employees, HR's Absent mark, what work on a weekly off or
-- holiday earns (and its approval), and the monthly limit on requests.

alter table attendance_settings
    add column correction_monthly_limit    integer     not null default 0 check (correction_monthly_limit between 0 and 100),
    add column weekly_off_reward           varchar(8)  not null default 'NONE' check (weekly_off_reward in ('NONE', 'PAY', 'DAY_OFF')),
    add column holiday_reward              varchar(8)  not null default 'NONE' check (holiday_reward in ('NONE', 'PAY', 'DAY_OFF')),
    add column weekly_off_reward_from      date,
    add column holiday_reward_from         date,
    add column off_day_needs_approval      boolean     not null default true;

alter table attendance_days
    add column marked_absent_reason varchar(500),
    add column reward               varchar(8)   not null default 'NONE' check (reward in ('NONE', 'PAY', 'DAY_OFF')),
    add column reward_days          numeric(2,1) not null default 0,
    add column reward_status        varchar(10)  not null default 'NONE' check (reward_status in ('NONE', 'PENDING', 'APPROVED', 'REJECTED')),
    add column reward_request_id    uuid;
create index attendance_days_reward_request on attendance_days (tenant_id, reward_request_id) where reward_request_id is not null;

-- A punch added by an approved request.
alter table punches drop constraint punches_source_check;
alter table punches add constraint punches_source_check check (source in ('PHONE', 'COMPUTER', 'HR', 'MACHINE', 'REQUEST'));

create table attendance_corrections (
    id                  uuid         primary key,
    tenant_id           uuid         not null references tenants (id),
    employee_id         uuid         not null references employees (id),
    work_date           date         not null,
    type                varchar(16)  not null check (type in ('CORRECTION', 'REGULARIZATION')),
    effect              varchar(12)  check (effect in ('REMOVE_MARKS', 'PRESENT', 'HALF_DAY')),
    reason              varchar(500) not null,
    status              varchar(10)  not null check (status in ('OPEN', 'APPROVED', 'REJECTED', 'WITHDRAWN')),
    approval_request_id uuid,
    decided_by          uuid,
    decided_at          timestamptz,
    created_at          timestamptz  not null,
    created_by          uuid,
    updated_at          timestamptz  not null,
    updated_by          uuid,
    version             bigint       not null,
    check ((type = 'REGULARIZATION') = (effect is not null))
);
create index attendance_corrections_person on attendance_corrections (tenant_id, employee_id, work_date);
create index attendance_corrections_open on attendance_corrections (tenant_id, work_date) where status = 'OPEN';
create index attendance_corrections_request on attendance_corrections (tenant_id, approval_request_id);
-- One waiting request per person and day.
create unique index attendance_corrections_one_open on attendance_corrections (tenant_id, employee_id, work_date) where status = 'OPEN';

-- The punches a correction asks to add or cancel.
create table attendance_correction_lines (
    id            uuid        primary key,
    tenant_id     uuid        not null references tenants (id),
    correction_id uuid        not null references attendance_corrections (id) on delete cascade,
    action        varchar(6)  not null check (action in ('ADD', 'REMOVE')),
    kind          varchar(3)  not null check (kind in ('IN', 'OUT')),
    local_at      timestamp   not null,
    punch_id      uuid,
    created_at    timestamptz not null,
    created_by    uuid,
    updated_at    timestamptz not null,
    updated_by    uuid,
    version       bigint      not null
);
create index attendance_correction_lines_parent on attendance_correction_lines (tenant_id, correction_id);

do $$
declare t text;
begin
    foreach t in array array['attendance_corrections', 'attendance_correction_lines']
    loop
        execute format('alter table %I enable row level security', t);
        execute format('alter table %I force row level security', t);
        execute format('create policy %I on %I using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id())',
                       t || '_company', t);
    end loop;
end $$;
