-- "Does not need to punch" is taken out (owner's decision, 2026-12-29): everybody's days are worked out from their
-- punches in the same way. It stops here when somebody has the setting, so no old day can change unnoticed.
alter table employee_punching no force row level security;
do $$
begin
    if exists (select 1 from employee_punching where not punch_needed) then
        raise exception 'Somebody is still set to "Does not need to punch". Set them back to punching first.';
    end if;
end $$;
drop table employee_punching;
