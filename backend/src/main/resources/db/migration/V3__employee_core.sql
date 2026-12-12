CREATE TABLE employee_code_settings(
 tenant_id uuid PRIMARY KEY REFERENCES tenants(id), prefix varchar(20) NOT NULL DEFAULT 'EMP',
 padding integer NOT NULL DEFAULT 5 CHECK(padding BETWEEN 1 AND 12),
 manual_allowed boolean NOT NULL DEFAULT false,
 CHECK(prefix ~ '^[A-Z][A-Z0-9_-]{0,19}$')
);
CREATE TABLE employee_code_counters(
 tenant_id uuid PRIMARY KEY REFERENCES tenants(id), next_value bigint NOT NULL DEFAULT 1 CHECK(next_value>0)
);
CREATE TABLE employees(
 id uuid PRIMARY KEY, tenant_id uuid NOT NULL REFERENCES tenants(id),
 registration_key uuid NOT NULL, employee_code varchar(40) NOT NULL,
 first_name varchar(100) NOT NULL, middle_name varchar(100), last_name varchar(100) NOT NULL,
 display_name varchar(250) NOT NULL,
 work_email varchar(254), work_phone varchar(30),
 record_status varchar(10) NOT NULL CHECK(record_status IN ('DRAFT','ACTIVE','INACTIVE')),
 version bigint NOT NULL DEFAULT 0, created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(tenant_id,id), UNIQUE(tenant_id,employee_code), UNIQUE(tenant_id,registration_key),
 CHECK(employee_code ~ '^[A-Z0-9][A-Z0-9_-]{1,39}$')
);
CREATE INDEX employee_directory_idx ON employees(tenant_id,record_status,display_name);
CREATE TABLE employee_personal_details(
 tenant_id uuid NOT NULL, employee_id uuid NOT NULL, date_of_birth date, gender varchar(50),
 personal_email varchar(254), mobile_number varchar(30), alternate_mobile varchar(30),
 blood_group varchar(10), marital_status varchar(30), nationality varchar(100),
 qualification varchar(200), previous_experience_months integer CHECK(previous_experience_months>=0),
 previous_employer varchar(200), updated_at timestamptz NOT NULL DEFAULT now(),
 PRIMARY KEY(tenant_id,employee_id), FOREIGN KEY(tenant_id,employee_id) REFERENCES employees(tenant_id,id)
);
CREATE TABLE employee_addresses(
 id uuid PRIMARY KEY, tenant_id uuid NOT NULL, employee_id uuid NOT NULL,
 address_type varchar(20) NOT NULL CHECK(address_type IN ('CURRENT','PERMANENT')),
 line1 varchar(250) NOT NULL, line2 varchar(250), city varchar(100), state varchar(100),
 postal_code varchar(20), country varchar(2) NOT NULL,
 UNIQUE(tenant_id,employee_id,address_type), FOREIGN KEY(tenant_id,employee_id) REFERENCES employees(tenant_id,id)
);
CREATE TABLE employee_emergency_contacts(
 id uuid PRIMARY KEY, tenant_id uuid NOT NULL, employee_id uuid NOT NULL,
 contact_name varchar(200) NOT NULL, relationship varchar(100) NOT NULL,
 mobile_number varchar(30) NOT NULL, alternate_number varchar(30), is_primary boolean NOT NULL DEFAULT false,
 FOREIGN KEY(tenant_id,employee_id) REFERENCES employees(tenant_id,id)
);
CREATE UNIQUE INDEX employee_primary_contact_idx ON employee_emergency_contacts(tenant_id,employee_id) WHERE is_primary;
CREATE TABLE employee_employments(
 id uuid PRIMARY KEY, tenant_id uuid NOT NULL, employee_id uuid NOT NULL,
 legal_entity_id uuid NOT NULL, date_of_joining date NOT NULL,
 employment_type_id uuid NOT NULL, employee_category_id uuid,
 employment_status varchar(20) NOT NULL CHECK(employment_status IN ('PRE_JOINING','ACTIVE','NOTICE_PERIOD','EXITED','CANCELLED')),
 probation_status varchar(20) NOT NULL CHECK(probation_status IN ('NOT_APPLICABLE','ON_PROBATION','CONFIRMED')),
 probation_end_date date, confirmation_date date, effective_from date NOT NULL, effective_to date,
 CHECK(effective_to IS NULL OR effective_to>=effective_from),
 CHECK(probation_end_date IS NULL OR probation_end_date>=date_of_joining),
 CHECK(confirmation_date IS NULL OR confirmation_date>=date_of_joining),
 UNIQUE(tenant_id,id), UNIQUE(tenant_id,id,employee_id),
 FOREIGN KEY(tenant_id,employee_id) REFERENCES employees(tenant_id,id),
 FOREIGN KEY(tenant_id,legal_entity_id) REFERENCES legal_entities(tenant_id,id),
 FOREIGN KEY(tenant_id,employment_type_id) REFERENCES employment_types(tenant_id,id),
 FOREIGN KEY(tenant_id,employee_category_id) REFERENCES employee_categories(tenant_id,id)
);
CREATE UNIQUE INDEX one_current_employment_idx ON employee_employments(tenant_id,employee_id) WHERE effective_to IS NULL;
CREATE TABLE employee_assignments(
 id uuid PRIMARY KEY, tenant_id uuid NOT NULL, employee_id uuid NOT NULL, employment_id uuid NOT NULL,
 branch_id uuid NOT NULL, department_id uuid NOT NULL, designation_id uuid NOT NULL,
 job_grade_id uuid, work_location_id uuid NOT NULL, reporting_manager_id uuid,
 effective_from date NOT NULL, effective_to date,
 CHECK(effective_to IS NULL OR effective_to>=effective_from), CHECK(reporting_manager_id IS DISTINCT FROM employee_id),
 UNIQUE(tenant_id,id),
 FOREIGN KEY(tenant_id,employee_id) REFERENCES employees(tenant_id,id),
 FOREIGN KEY(tenant_id,employment_id,employee_id) REFERENCES employee_employments(tenant_id,id,employee_id),
 FOREIGN KEY(tenant_id,branch_id) REFERENCES branches(tenant_id,id),
 FOREIGN KEY(tenant_id,department_id) REFERENCES departments(tenant_id,id),
 FOREIGN KEY(tenant_id,designation_id) REFERENCES designations(tenant_id,id),
 FOREIGN KEY(tenant_id,job_grade_id) REFERENCES job_grades(tenant_id,id),
 FOREIGN KEY(tenant_id,work_location_id,branch_id) REFERENCES work_locations(tenant_id,id,branch_id),
 FOREIGN KEY(tenant_id,reporting_manager_id) REFERENCES employees(tenant_id,id)
);
CREATE UNIQUE INDEX one_current_assignment_idx ON employee_assignments(tenant_id,employee_id) WHERE effective_to IS NULL;
CREATE INDEX employee_branch_idx ON employee_assignments(tenant_id,branch_id,employee_id) WHERE effective_to IS NULL;
CREATE INDEX employee_manager_idx ON employee_assignments(tenant_id,reporting_manager_id) WHERE effective_to IS NULL;
CREATE TABLE employee_history(
 id uuid PRIMARY KEY, tenant_id uuid NOT NULL, employee_id uuid NOT NULL, event_type varchar(50) NOT NULL,
 previous_value jsonb, new_value jsonb NOT NULL, effective_date date NOT NULL,
 reason varchar(1000) NOT NULL, changed_by uuid NOT NULL, created_at timestamptz NOT NULL DEFAULT now(),
 FOREIGN KEY(tenant_id,employee_id) REFERENCES employees(tenant_id,id),
 FOREIGN KEY(tenant_id,changed_by) REFERENCES tenant_memberships(tenant_id,user_id)
);
CREATE INDEX employee_history_idx ON employee_history(tenant_id,employee_id,created_at DESC);

ALTER TABLE employees ENABLE ROW LEVEL SECURITY;
ALTER TABLE employees FORCE ROW LEVEL SECURITY;
CREATE POLICY employees_read ON employees FOR SELECT USING(has_permission(tenant_id,'employee.profile.view'));
CREATE POLICY employees_insert ON employees FOR INSERT WITH CHECK(has_permission(tenant_id,'employee.profile.create'));
GRANT SELECT,INSERT ON employees TO hrerp_app;
CREATE POLICY employees_update ON employees FOR UPDATE USING(has_permission(tenant_id,'employee.profile.update')) WITH CHECK(has_permission(tenant_id,'employee.profile.update'));
GRANT UPDATE ON employees TO hrerp_app;

ALTER TABLE employee_personal_details ENABLE ROW LEVEL SECURITY;
ALTER TABLE employee_personal_details FORCE ROW LEVEL SECURITY;
CREATE POLICY employee_personal_details_read ON employee_personal_details FOR SELECT USING(has_permission(tenant_id,'employee.personal.view'));
CREATE POLICY employee_personal_details_insert ON employee_personal_details FOR INSERT WITH CHECK(has_permission(tenant_id,'employee.personal.update'));
GRANT SELECT,INSERT ON employee_personal_details TO hrerp_app;
CREATE POLICY employee_personal_details_update ON employee_personal_details FOR UPDATE USING(has_permission(tenant_id,'employee.personal.update')) WITH CHECK(has_permission(tenant_id,'employee.personal.update'));
GRANT UPDATE ON employee_personal_details TO hrerp_app;

ALTER TABLE employee_addresses ENABLE ROW LEVEL SECURITY;
ALTER TABLE employee_addresses FORCE ROW LEVEL SECURITY;
CREATE POLICY employee_addresses_read ON employee_addresses FOR SELECT USING(has_permission(tenant_id,'employee.personal.view'));
CREATE POLICY employee_addresses_insert ON employee_addresses FOR INSERT WITH CHECK(has_permission(tenant_id,'employee.personal.update'));
GRANT SELECT,INSERT ON employee_addresses TO hrerp_app;
CREATE POLICY employee_addresses_update ON employee_addresses FOR UPDATE USING(has_permission(tenant_id,'employee.personal.update')) WITH CHECK(has_permission(tenant_id,'employee.personal.update'));
GRANT UPDATE ON employee_addresses TO hrerp_app;

ALTER TABLE employee_emergency_contacts ENABLE ROW LEVEL SECURITY;
ALTER TABLE employee_emergency_contacts FORCE ROW LEVEL SECURITY;
CREATE POLICY employee_emergency_contacts_read ON employee_emergency_contacts FOR SELECT USING(has_permission(tenant_id,'employee.personal.view'));
CREATE POLICY employee_emergency_contacts_insert ON employee_emergency_contacts FOR INSERT WITH CHECK(has_permission(tenant_id,'employee.personal.update'));
GRANT SELECT,INSERT ON employee_emergency_contacts TO hrerp_app;
CREATE POLICY employee_emergency_contacts_update ON employee_emergency_contacts FOR UPDATE USING(has_permission(tenant_id,'employee.personal.update')) WITH CHECK(has_permission(tenant_id,'employee.personal.update'));
GRANT UPDATE ON employee_emergency_contacts TO hrerp_app;

ALTER TABLE employee_employments ENABLE ROW LEVEL SECURITY;
ALTER TABLE employee_employments FORCE ROW LEVEL SECURITY;
CREATE POLICY employee_employments_read ON employee_employments FOR SELECT USING(has_permission(tenant_id,'employee.profile.view'));
CREATE POLICY employee_employments_insert ON employee_employments FOR INSERT WITH CHECK(has_permission(tenant_id,'employee.employment.update'));
GRANT SELECT,INSERT ON employee_employments TO hrerp_app;
CREATE POLICY employee_employments_update ON employee_employments FOR UPDATE USING(has_permission(tenant_id,'employee.employment.update')) WITH CHECK(has_permission(tenant_id,'employee.employment.update'));
GRANT UPDATE ON employee_employments TO hrerp_app;

ALTER TABLE employee_assignments ENABLE ROW LEVEL SECURITY;
ALTER TABLE employee_assignments FORCE ROW LEVEL SECURITY;
CREATE POLICY employee_assignments_read ON employee_assignments FOR SELECT USING(has_permission(tenant_id,'employee.profile.view'));
CREATE POLICY employee_assignments_insert ON employee_assignments FOR INSERT WITH CHECK(has_permission(tenant_id,'employee.employment.update'));
GRANT SELECT,INSERT ON employee_assignments TO hrerp_app;
CREATE POLICY employee_assignments_update ON employee_assignments FOR UPDATE USING(has_permission(tenant_id,'employee.employment.update')) WITH CHECK(has_permission(tenant_id,'employee.employment.update'));
GRANT UPDATE ON employee_assignments TO hrerp_app;

ALTER TABLE employee_history ENABLE ROW LEVEL SECURITY;
ALTER TABLE employee_history FORCE ROW LEVEL SECURITY;
CREATE POLICY employee_history_read ON employee_history FOR SELECT USING(has_permission(tenant_id,'employee.history.view'));
CREATE POLICY employee_history_insert ON employee_history FOR INSERT WITH CHECK(has_permission(tenant_id,'employee.employment.update'));
GRANT SELECT,INSERT ON employee_history TO hrerp_app;

ALTER TABLE employee_code_settings ENABLE ROW LEVEL SECURITY;
ALTER TABLE employee_code_settings FORCE ROW LEVEL SECURITY;
CREATE POLICY employee_code_settings_read ON employee_code_settings FOR SELECT USING(authenticated_tenant(tenant_id));
CREATE POLICY employee_code_settings_insert ON employee_code_settings FOR INSERT WITH CHECK(has_permission(tenant_id,'configuration.manage'));
GRANT SELECT,INSERT ON employee_code_settings TO hrerp_app;
CREATE POLICY employee_code_settings_update ON employee_code_settings FOR UPDATE USING(has_permission(tenant_id,'configuration.manage')) WITH CHECK(has_permission(tenant_id,'configuration.manage'));
GRANT UPDATE ON employee_code_settings TO hrerp_app;

ALTER TABLE employee_code_counters ENABLE ROW LEVEL SECURITY;
ALTER TABLE employee_code_counters FORCE ROW LEVEL SECURITY;
CREATE POLICY employee_code_counters_read ON employee_code_counters FOR SELECT USING(has_permission(tenant_id,'employee.profile.create'));
CREATE POLICY employee_code_counters_insert ON employee_code_counters FOR INSERT WITH CHECK(has_permission(tenant_id,'employee.profile.create'));
GRANT SELECT,INSERT ON employee_code_counters TO hrerp_app;
CREATE POLICY employee_code_counters_update ON employee_code_counters FOR UPDATE USING(has_permission(tenant_id,'employee.profile.create')) WITH CHECK(has_permission(tenant_id,'employee.profile.create'));
GRANT UPDATE ON employee_code_counters TO hrerp_app;

