-- The note on a step that was sent to the Company admins now also names the role nobody else holds
-- ("role.empty:b:HR_MANAGER" or "role.empty:c:<role name>"), so it needs more than 60 characters.
alter table approval_steps alter column resolve_note type varchar(200);
