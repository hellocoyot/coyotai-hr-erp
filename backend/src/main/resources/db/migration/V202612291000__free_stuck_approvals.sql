-- Overtime, extra shift and day-off requests are made by the app. If the person withdrew one, or it was sent back to
-- them, nothing ever sent it again: the day waited for ever and its month could not be locked. Such requests can now
-- only be approved or rejected; the rows already stuck go to HR, who decides them on the Attendance page.
alter table approval_requests no force row level security;
alter table approval_steps no force row level security;
alter table attendance_days no force row level security;
alter table extra_shifts no force row level security;

update approval_steps s set status = 'SKIPPED'
from approval_requests r
where r.id = s.request_id and r.status = 'SENT_BACK' and s.status in ('PENDING', 'WAITING')
  and r.type in ('attendance.overtime', 'attendance.dayoff', 'attendance.extrashift');
update approval_requests set status = 'CANCELLED', finished_at = now(), updated_at = now()
where status = 'SENT_BACK' and type in ('attendance.overtime', 'attendance.dayoff', 'attendance.extrashift');

update attendance_days d set overtime_request_id = null
from approval_requests r
where r.id = d.overtime_request_id and r.status = 'CANCELLED' and d.overtime_status = 'PENDING';
update attendance_days d set day_off_request_id = null
from approval_requests r
where r.id = d.day_off_request_id and r.status = 'CANCELLED' and d.day_off_status = 'PENDING';
update extra_shifts e set approval_request_id = null
from approval_requests r
where r.id = e.approval_request_id and r.status = 'CANCELLED' and e.approval_status = 'PENDING';

alter table approval_requests force row level security;
alter table approval_steps force row level security;
alter table attendance_days force row level security;
alter table extra_shifts force row level security;
