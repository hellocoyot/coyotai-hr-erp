-- HR may cancel approved leave, also leave the person asked for. Who did it, when and why is kept beside the leave.
alter table leave_cancellations add column by_hr boolean not null default false;
