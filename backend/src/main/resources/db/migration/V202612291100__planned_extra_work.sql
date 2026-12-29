-- Step 2.6c (docs/specs/2.6c-planned-extra-work.md; owner, 2026-12-29): overtime, extra shifts and work on a day off
-- are asked for before the work and answered by the employee. They share the table that already takes part in sharing
-- out the punches, so no minute can count twice.
alter table extra_shifts
    add column kind varchar(20) not null default 'EXTRA_SHIFT' check (kind in ('EXTRA_SHIFT', 'OVERTIME', 'DAY_OFF')),
    -- The planned time on the branch's clock. Empty for extra shifts of before this step: those follow their shift.
    add column starts_at timestamp,
    add column ends_at timestamp,
    -- Extra shifts that exist already count as accepted.
    add column answer varchar(20) not null default 'ACCEPTED'
        check (answer in ('WAITING', 'ACCEPTED', 'DECLINED', 'NO_ANSWER')),
    add column answered_at timestamptz,
    add column answered_by uuid,
    add column answer_note varchar(500),
    add column benefit varchar(20) check (benefit in ('COMP_OFF', 'EXTRA_PAY', 'BOTH', 'EMPLOYEE_CHOOSES')),
    -- What was worked inside the planned time.
    add column counted_minutes integer not null default 0,
    add column asked_by uuid,
    alter column shift_id drop not null,
    drop constraint extra_shifts_state_check,
    add constraint extra_shifts_state_check
        check (state in ('PLANNED', 'IN_PROGRESS', 'WORKED', 'NOT_WORKED', 'MISSING_PUNCH', 'DAY_CHANGED')),
    add constraint extra_shifts_shift check ((kind = 'EXTRA_SHIFT') = (shift_id is not null)),
    add constraint extra_shifts_times check (kind = 'EXTRA_SHIFT' or (starts_at is not null and ends_at is not null)),
    add constraint extra_shifts_order check (ends_at > starts_at),
    add constraint extra_shifts_benefit check ((kind = 'DAY_OFF') = (benefit is not null));

alter table extra_shifts no force row level security;
update extra_shifts set asked_by = created_by,
    counted_minutes = case when counts_as = 'OVERTIME' then overtime_minutes + over_limit_minutes else worked_minutes end;
alter table extra_shifts force row level security;

drop index extra_shifts_once;
create unique index extra_shifts_once on extra_shifts (tenant_id, employee_id, work_date, shift_id)
    where not removed and shift_id is not null and answer in ('WAITING', 'ACCEPTED');
create index extra_shifts_unanswered on extra_shifts (tenant_id, ends_at) where answer = 'WAITING' and not removed;

-- What happened to a request: who asked, changed, answered, cancelled or confirmed it, and when.
create table extra_work_events (
    id            uuid         primary key,
    tenant_id     uuid         not null references tenants (id),
    extra_work_id uuid         not null references extra_shifts (id),
    action        varchar(20)  not null check (action in ('ASKED', 'CHANGED', 'ACCEPTED', 'DECLINED', 'NO_ANSWER',
                                                          'CANCELLED', 'CONFIRMED', 'REJECTED')),
    -- The planned time at that moment, or the hours that were confirmed or rejected.
    details       varchar(200),
    note          varchar(500),
    created_at    timestamptz  not null,
    created_by    uuid,
    updated_at    timestamptz  not null,
    updated_by    uuid,
    version       bigint       not null
);
create index extra_work_events_of on extra_work_events (tenant_id, extra_work_id, created_at);
alter table extra_work_events enable row level security;
alter table extra_work_events force row level security;
create policy extra_work_events_company on extra_work_events
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());

-- The company's choices. They count from a date, like the other attendance rules.
alter table attendance_settings
    add column extra_work_answer boolean not null default true,
    add column overtime_late_first boolean not null default false,
    add column weekly_off_benefit varchar(20) not null default 'COMP_OFF'
        check (weekly_off_benefit in ('COMP_OFF', 'EXTRA_PAY', 'BOTH', 'EMPLOYEE_CHOOSES')),
    add column holiday_benefit varchar(20) not null default 'COMP_OFF'
        check (holiday_benefit in ('COMP_OFF', 'EXTRA_PAY', 'BOTH', 'EMPLOYEE_CHOOSES'));
alter table attendance_rule_versions
    add column extra_work_answer boolean not null default true,
    add column overtime_late_first boolean not null default false,
    add column weekly_off_benefit varchar(20) not null default 'COMP_OFF'
        check (weekly_off_benefit in ('COMP_OFF', 'EXTRA_PAY', 'BOTH', 'EMPLOYEE_CHOOSES')),
    add column holiday_benefit varchar(20) not null default 'COMP_OFF'
        check (holiday_benefit in ('COMP_OFF', 'EXTRA_PAY', 'BOTH', 'EMPLOYEE_CHOOSES'));
