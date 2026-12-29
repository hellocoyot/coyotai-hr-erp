-- LOCAL DEVELOPMENT ONLY. Removes the records the browser tests create
-- (names with a random number, such as "Kochi 123456"). Run as the database owner:
--   docker compose exec -T postgres psql -U postgres -d hr -v ON_ERROR_STOP=1 -1 < docker/dev/clean-test-data.sql
create temp table test_users as select id from users where email ~ '^person[0-9]+@example\.test$';
create temp table test_roles as select id from roles where name ~ '^Coordinator [0-9]+$';
create temp table test_memberships as select id from memberships where user_id in (select id from test_users);

-- Employees the browser test invited to sign in (step 1.12) point at these accounts; let go of them first.
update employees set user_id = null where user_id in (select id from test_users);
delete from membership_roles where membership_id in (select id from test_memberships) or role_id in (select id from test_roles);
delete from role_permissions where role_id in (select id from test_roles);
delete from roles where id in (select id from test_roles);
delete from memberships where id in (select id from test_memberships);
-- Their attendance and leave requests, and the messages about those requests or sent to them.
create temp table test_attendance_requests as select id from approval_requests where requester_id in (select id from test_users) and (type like 'attendance.%' or type like 'leave.%');
delete from notifications where user_id in (select id from test_users) or title ~ 'E2E[0-9]+' or body ~ 'E2E[0-9]+';
delete from notification_preferences where user_id in (select id from test_users);
delete from approval_events where request_id in (select id from test_attendance_requests);
delete from approval_steps where request_id in (select id from test_attendance_requests);
delete from approval_requests where id in (select id from test_attendance_requests);
delete from login_events where user_id in (select id from test_users);
delete from user_tokens where user_id in (select id from test_users);
delete from users where id in (select id from test_users);

-- Jobs and pay of the employees the browser test adds (before the departments, branches and titles they use).
create temp table test_employees as select id from employees where first_name ~ '^E2E[0-9]+$';
create temp table test_job_records as
  select id from employee_jobs where employee_id in (select id from test_employees)
  union all select id from employee_pay where employee_id in (select id from test_employees)
  union all select id from employee_records where employee_id in (select id from test_employees);
-- Letters the browser test makes (before their documents): the letters, their files, and the number counters.
create temp table test_letters as select id, file_id from letters where employee_id in (select id from test_employees);
delete from letters where id in (select id from test_letters);
update letter_counters c set last_number = coalesce((select max(substring(l.reference from '[0-9]+$')::int) from letters l
  where l.tenant_id = c.tenant_id and l.kind = c.kind and l.reference like '%/' || c.year || '/%'), 0);
delete from letter_signing where signer_name ~ '^E2E Signer [0-9]+$';
delete from audit_events where entity_id in (select id from test_letters)
   or (entity_type = 'Letter signing' and changes::text like '%E2E Signer%');

-- Documents the browser test adds (and the document type it makes), with their files and reminders.
create temp table test_documents as select id from employee_documents where employee_id in (select id from test_employees);
create temp table test_document_types as select id from document_types where name ~ '^Certificate [0-9]+$';
delete from employee_document_reminders where document_id in (select id from test_documents);
delete from employee_document_versions where document_id in (select id from test_documents);
delete from employee_documents where id in (select id from test_documents);
delete from document_type_mandatory where document_type_id in (select id from test_document_types);
delete from document_types where id in (select id from test_document_types);
delete from audit_events where entity_id in (select id from test_documents union all select id from test_document_types);
-- Policies the browser test adds (and their older files).
create temp table test_policies as select id from policies where title ~ '^E2E Policy [0-9]+$';
delete from policy_versions where policy_id in (select id from test_policies);
delete from policies where id in (select id from test_policies);
delete from audit_events where entity_id in (select id from test_policies);
delete from stored_files where file_name ~ '^e2e-policy';
delete from stored_files where file_name ~ '^e2e-doc';
delete from stored_files where id in (select file_id from test_letters) or file_name = 'e2e-sign.png';
delete from document_types where name = 'NOC' and id not in (select document_type_id from employee_documents);

-- Step 2.2: punches the browser test makes (by the test employee or added by HR for them), and the branch rule it
-- switches on and off again (a row that says "no GPS, computers anywhere" is the same as having no row).
create temp table test_punches as select id from punches where employee_id in (select id from test_employees);
delete from punch_exemptions where employee_id in (select id from test_employees);
delete from punches where id in (select id from test_punches);
create temp table test_punch_rules as select id from punch_rules where not gps_required and computer_allowed and office_networks = '';
delete from punch_rules where id in (select id from test_punch_rules);
delete from audit_events where entity_id in (select id from test_punches union all select id from test_punch_rules)
   or (entity_type = 'Punching rules' and at > now() - interval '30 minutes');

-- Steps 2.3 and 2.4: calculated days, alerts and attendance requests of the test employees (and of HR-added punches).
-- Step 2.6: leave the test employees asked for, and their balances.
delete from audit_events where entity_id in (select id from leave_requests where employee_id in (select id from test_employees)
  union all select id from leave_cancellations where employee_id in (select id from test_employees)
  union all select id from leave_openings where employee_id in (select id from test_employees)
  union all select id from leave_payouts where employee_id in (select id from test_employees)
  union all select id from optional_holiday_picks where employee_id in (select id from test_employees));
delete from optional_holiday_picks where employee_id in (select id from test_employees);
delete from leave_expiry_reminders where employee_id in (select id from test_employees);
delete from leave_payouts where employee_id in (select id from test_employees);
delete from leave_openings where employee_id in (select id from test_employees);
delete from leave_balance_lines where employee_id in (select id from test_employees);
delete from leave_cancellations where employee_id in (select id from test_employees);
delete from leave_request_days where employee_id in (select id from test_employees);
delete from leave_requests where employee_id in (select id from test_employees);
delete from attendance_correction_lines where correction_id in (select id from attendance_corrections where employee_id in (select id from test_employees));
delete from attendance_corrections where employee_id in (select id from test_employees);
delete from attendance_days where employee_id in (select id from test_employees);
delete from extra_work_events where extra_work_id in (select id from extra_shifts where employee_id in (select id from test_employees));
delete from extra_shifts where employee_id in (select id from test_employees);
delete from employee_shifts where employee_id in (select id from test_employees);
delete from attendance_alerts_sent where employee_id in (select id from test_employees);
delete from punches where employee_id in (select id from test_employees);
delete from employee_records where employee_id in (select id from test_employees);
delete from employee_pay where employee_id in (select id from test_employees);
delete from employee_jobs where employee_id in (select id from test_employees);
delete from audit_events where entity_id in (select id from test_job_records);
delete from designations where name ~ '^Role [0-9]+$';

-- Shifts, holiday calendars and holidays the time set-up browser test adds (step 2.1).
create temp table test_shifts as select id from shifts where name ~ '^E2E Shift [0-9]+$';
create temp table test_calendars as select id from holiday_calendars where name ~ '^E2E Holidays [0-9]+$';
delete from employee_shifts where shift_id in (select id from test_shifts);
delete from location_default_shifts where shift_id in (select id from test_shifts);
delete from location_holiday_calendars where calendar_id in (select id from test_calendars);
delete from audit_events where entity_id in (select id from holidays where calendar_id in (select id from test_calendars));
delete from holidays where calendar_id in (select id from test_calendars);
delete from holiday_calendars where id in (select id from test_calendars);
delete from shifts where id in (select id from test_shifts);
delete from audit_events where entity_id in (select id from test_shifts union all select id from test_calendars);

-- Leave types and policies the leave browser test adds (step 2.5). The order lists keep only policies that still exist.
create temp table test_leave_policies as select id, legal_entity_id from leave_policies where name ~ '^E2E Leave [0-9]+( copy)?$';
create temp table test_leave_types as select id from leave_types where name ~ '^E2E Type [0-9]+$';
create temp table test_leave_rows as
  select id from leave_policy_rules where policy_id in (select id from test_leave_policies) or leave_type_id in (select id from test_leave_types)
  union all select id from leave_policy_people where policy_id in (select id from test_leave_policies)
  union all select id from test_leave_policies union all select id from test_leave_types;
delete from leave_policy_rules where id in (select id from test_leave_rows);
delete from leave_policy_people where id in (select id from test_leave_rows);
delete from leave_policies where id in (select id from test_leave_policies);
delete from leave_types where id in (select id from test_leave_types);
delete from audit_events where entity_id in (select id from test_leave_rows);

create temp table test_locations as select id from locations where name ~ '^Kochi [0-9]+$';
delete from location_weekly_offs where location_id in (select id from test_locations);
delete from locations where id in (select id from test_locations);
create temp table test_entities as select id from legal_entities where name ~ '^Sunrise [0-9]+ Pvt Ltd$';
delete from legal_entity_registrations where legal_entity_id in (select id from test_entities);
delete from legal_entities where id in (select id from test_entities);
delete from departments where name ~ '^Nursing [0-9]+$';

-- Companies made by the platform browser test ("Test Co 123456") and their first admins.
create temp table test_tenants as select id from tenants where name ~ '^Test Co [0-9]+$';
create temp table test_owners as select id from users where email ~ '^owner[0-9]+@example\.test$';
do $$
declare t record;
begin
  -- Every table that holds a company's rows, except the company list itself and the people tables handled below.
  for t in select table_name from information_schema.columns
           where column_name = 'tenant_id' and table_schema = 'public'
             and table_name not in ('memberships', 'membership_roles', 'role_permissions', 'roles', 'tenants') loop
    execute format('delete from %I where tenant_id in (select id from test_tenants)', t.table_name);
  end loop;
end $$;
delete from membership_roles where tenant_id in (select id from test_tenants);
delete from role_permissions where tenant_id in (select id from test_tenants);
delete from roles where tenant_id in (select id from test_tenants);
delete from memberships where tenant_id in (select id from test_tenants);
delete from tenants where id in (select id from test_tenants);
delete from login_events where user_id in (select id from test_owners);
delete from user_tokens where user_id in (select id from test_owners);
delete from users where id in (select id from test_owners);

-- Platform users made by the platform browser test ("support123456@example.test").
create temp table test_support as select id from users where email ~ '^support[0-9]+@example\.test$';
delete from platform_events where detail ~ 'support[0-9]+@example\.test' or actor_user_id in (select id from test_support);
delete from login_events where user_id in (select id from test_support);
delete from user_tokens where user_id in (select id from test_support);
delete from users where id in (select id from test_support);

-- Requests the browser test sends (the sample request for the admin is kept).
delete from notifications where title like '%Browser test request%' or body like '%Browser test request%';
delete from approval_events where request_id in (select id from approval_requests where title like 'Browser test request %');
delete from approval_steps where request_id in (select id from approval_requests where title like 'Browser test request %');
delete from approval_requests where title like 'Browser test request %';

-- The file the import browser test uploads.
delete from import_batches where file_name = 'departments.xlsx';
delete from stored_files where file_name = 'departments.xlsx' and purpose = 'import';

-- The logo the browser test uploads (already removed by the test; this clears the leftover list entry and its audit rows).
delete from stored_files where file_name = 'e2e-logo.png' and deleted_at is not null
  and id not in (select logo_file_id from company_settings where logo_file_id is not null);

-- Audit entries about the test records above (the log is added-only for the app, but this is a local clean-up).
delete from audit_events
where summary ~ '(Kochi|Sunrise|Nursing|Coordinator) [0-9]{6}'
   or actor_email ~ '^(person|owner|support)[0-9]+@example\.test$'
   or summary like '%Browser test request%'
   or (entity_type = 'Report' and at > now() - interval '30 minutes')
   or summary like 'Imported departments from departments.xlsx%'
   or (entity_type = 'File' and changes::text like '%departments.xlsx%')
   or (entity_type = 'Department' and changes::text ~ 'Nursing 90000[12]')
   or (entity_type = 'File' and changes::text like '%e2e-logo.png%')
   or (entity_type = 'File' and changes::text like '%e2e-doc%')
   or (entity_type = 'Company settings' and changes::text like '%TST%');

-- Employees the browser test adds ("E2E123456 Tester"), their ID numbers and bank accounts, and its custom field.
delete from employee_identifiers where employee_id in (select id from test_employees);
delete from employee_bank_accounts where employee_id in (select id from test_employees);
update departments set head_employee_id = null where head_employee_id in (select id from test_employees);
delete from employees where id in (select id from test_employees);
delete from custom_fields where name ~ '^Shirt size [0-9]+$';

-- Step 1.9: announcements made by the browser test.
create temp table test_announcements as select id from announcements where title ~ '^E2E Announcement [0-9]+$';
delete from announcement_reads where announcement_id in (select id from test_announcements);
delete from announcements where id in (select id from test_announcements);
delete from audit_events where entity_id in (select id from test_announcements);
delete from notifications where title ~ '^New announcement: E2E Announcement [0-9]+$';
