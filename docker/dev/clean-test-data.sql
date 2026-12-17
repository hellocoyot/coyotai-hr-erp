-- LOCAL DEVELOPMENT ONLY. Removes the records the browser tests create
-- (names with a random number, such as "Kochi 123456"). Run as the database owner:
--   docker compose exec -T postgres psql -U postgres -d hr -v ON_ERROR_STOP=1 -1 < docker/dev/clean-test-data.sql
create temp table test_users as select id from users where email ~ '^person[0-9]+@example\.test$';
create temp table test_roles as select id from roles where name ~ '^Coordinator [0-9]+$';
create temp table test_memberships as select id from memberships where user_id in (select id from test_users);

delete from membership_roles where membership_id in (select id from test_memberships) or role_id in (select id from test_roles);
delete from role_permissions where role_id in (select id from test_roles);
delete from roles where id in (select id from test_roles);
delete from memberships where id in (select id from test_memberships);
delete from login_events where user_id in (select id from test_users);
delete from user_tokens where user_id in (select id from test_users);
delete from users where id in (select id from test_users);

create temp table test_locations as select id from locations where name ~ '^Kochi [0-9]+$';
delete from location_weekly_offs where location_id in (select id from test_locations);
delete from locations where id in (select id from test_locations);
create temp table test_entities as select id from legal_entities where name ~ '^Sunrise [0-9]+ Pvt Ltd$';
delete from legal_entity_registrations where legal_entity_id in (select id from test_entities);
delete from legal_entities where id in (select id from test_entities);
delete from departments where name ~ '^Nursing [0-9]+$';
