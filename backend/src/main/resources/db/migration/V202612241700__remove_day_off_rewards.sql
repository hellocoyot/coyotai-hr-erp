-- The owner removed the reward for work on a weekly off or holiday (extra pay or a day off) and its approval:
-- it is not in the requirements. Compensatory off is built with leave (steps 2.5 and 2.6).
drop index attendance_days_reward_request;
alter table attendance_days
    drop column reward,
    drop column reward_days,
    drop column reward_status,
    drop column reward_request_id;
alter table attendance_settings
    drop column weekly_off_reward,
    drop column holiday_reward,
    drop column weekly_off_reward_from,
    drop column holiday_reward_from,
    drop column off_day_needs_approval;
