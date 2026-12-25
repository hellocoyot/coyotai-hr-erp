-- Work on a weekly off or holiday is approved by the reporting manager before it earns anything (owner, 2026-12-25;
-- replaces the removal of 2026-12-24). A company setting, switched on, counting from a date like the overtime rules.
-- Days before 2026-12-25 keep their result: the code never asks approval for them.
alter table attendance_settings add column day_off_needs_approval boolean not null default true;
alter table attendance_rule_versions add column day_off_needs_approval boolean not null default true;

-- NONE: no approval is needed, or nothing was worked. The request is empty when the person has no sign-in: HR decides.
alter table attendance_days
    add column day_off_status varchar(10) not null default 'NONE'
        check (day_off_status in ('NONE', 'PENDING', 'APPROVED', 'REJECTED')),
    add column day_off_request_id uuid;
create index attendance_days_day_off_request on attendance_days (tenant_id, day_off_request_id)
    where day_off_request_id is not null;
