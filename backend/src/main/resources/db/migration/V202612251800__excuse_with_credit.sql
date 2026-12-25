-- Excused lateness and leaving early (rule R3 of the working-time plan): the person who approves chooses whether only the
-- mark goes, or the missed time is credited too.

-- What the approver chose, for requests that offer a choice; empty for all others.
alter table approval_requests add column choice varchar(30);

alter table attendance_corrections add column credit_missed_time boolean not null default false;
alter table attendance_corrections add constraint attendance_corrections_credit
    check (not credit_missed_time or effect = 'REMOVE_MARKS');

-- Minutes credited on top of the real worked minutes, which never change.
alter table attendance_days add column credit_minutes integer not null default 0;
