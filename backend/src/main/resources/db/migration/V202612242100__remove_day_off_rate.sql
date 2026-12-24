-- No overtime is counted on weekly offs and holidays, so the rate for them was never used (owner: remove it).
alter table attendance_settings drop column overtime_rate_off_day;
alter table attendance_rule_versions drop column overtime_rate_off_day;
