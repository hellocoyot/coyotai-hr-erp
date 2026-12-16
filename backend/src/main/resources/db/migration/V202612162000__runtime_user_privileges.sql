-- Tables created by later migrations are usable, but not owned, by the runtime user.
grant usage on schema public to hr_app;
alter default privileges in schema public grant select, insert, update, delete on tables to hr_app;
alter default privileges in schema public grant usage, select on sequences to hr_app;
