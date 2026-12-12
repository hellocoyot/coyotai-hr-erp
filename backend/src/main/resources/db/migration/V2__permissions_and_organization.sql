-- Extend the existing identity/tenant foundation; V1 remains immutable.
CREATE FUNCTION authenticated_tenant(row_tenant uuid) RETURNS boolean
LANGUAGE sql STABLE SECURITY INVOKER SET search_path=pg_catalog,public AS $$
 SELECT row_tenant = nullif(current_setting('app.tenant_id',true),'')::uuid
 AND EXISTS (SELECT 1 FROM public.tenant_memberships m JOIN public.tenants t ON t.id=m.tenant_id
   WHERE m.tenant_id=row_tenant AND m.status='ACTIVE' AND t.status IN ('ACTIVE','TRIAL'))
$$;
REVOKE ALL ON FUNCTION authenticated_tenant(uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION authenticated_tenant(uuid) TO hrerp_app;

CREATE TABLE permissions(code varchar(100) PRIMARY KEY, module varchar(40) NOT NULL);
INSERT INTO permissions(code,module) VALUES
('organization.view','organization'),('organization.manage','organization'),
('access.view','identity'),('access.manage','identity'),('configuration.manage','configuration'),
('employee.profile.view','employee'),('employee.profile.create','employee'),
('employee.profile.update','employee'),('employee.profile.deactivate','employee'),
('employee.personal.view','employee'),('employee.personal.update','employee'),
('employee.employment.view','employee'),('employee.employment.update','employee'),
('employee.history.view','employee'),('employee.report.view','employee'),
('employee.export.execute','employee');
CREATE TABLE roles(
 id uuid PRIMARY KEY, tenant_id uuid NOT NULL REFERENCES tenants(id),
 code varchar(40) NOT NULL, name varchar(100) NOT NULL, status varchar(10) NOT NULL DEFAULT 'ACTIVE'
 CHECK(status IN ('ACTIVE','INACTIVE')), UNIQUE(tenant_id,id), UNIQUE(tenant_id,code)
);
CREATE TABLE role_permissions(
 tenant_id uuid NOT NULL, role_id uuid NOT NULL, permission_code varchar(100) NOT NULL REFERENCES permissions(code),
 PRIMARY KEY(tenant_id,role_id,permission_code), FOREIGN KEY(tenant_id,role_id) REFERENCES roles(tenant_id,id)
);
CREATE TABLE user_role_assignments(
 tenant_id uuid NOT NULL, membership_id uuid NOT NULL, role_id uuid NOT NULL,
 PRIMARY KEY(tenant_id,membership_id,role_id),
 FOREIGN KEY(tenant_id,membership_id) REFERENCES tenant_memberships(tenant_id,id),
 FOREIGN KEY(tenant_id,role_id) REFERENCES roles(tenant_id,id)
);

CREATE TABLE legal_entities(
 id uuid PRIMARY KEY, tenant_id uuid NOT NULL REFERENCES tenants(id),
 code varchar(40) NOT NULL CHECK(code ~ '^[A-Z0-9][A-Z0-9_-]{1,39}$'),
 name varchar(200) NOT NULL, description varchar(1000),
 status varchar(10) NOT NULL DEFAULT 'ACTIVE' CHECK(status IN ('ACTIVE','INACTIVE')),
 version bigint NOT NULL DEFAULT 0,
 created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(tenant_id,id), UNIQUE(tenant_id,code), country varchar(2) NOT NULL DEFAULT 'IN'
);

CREATE TABLE branches(
 id uuid PRIMARY KEY, tenant_id uuid NOT NULL REFERENCES tenants(id),
 code varchar(40) NOT NULL CHECK(code ~ '^[A-Z0-9][A-Z0-9_-]{1,39}$'),
 name varchar(200) NOT NULL, description varchar(1000),
 status varchar(10) NOT NULL DEFAULT 'ACTIVE' CHECK(status IN ('ACTIVE','INACTIVE')),
 version bigint NOT NULL DEFAULT 0,
 created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(tenant_id,id), UNIQUE(tenant_id,code), legal_entity_id uuid NOT NULL, city varchar(100), country varchar(2) NOT NULL DEFAULT 'IN', FOREIGN KEY (tenant_id,legal_entity_id) REFERENCES legal_entities(tenant_id,id), UNIQUE(tenant_id,id,legal_entity_id)
);

CREATE TABLE departments(
 id uuid PRIMARY KEY, tenant_id uuid NOT NULL REFERENCES tenants(id),
 code varchar(40) NOT NULL CHECK(code ~ '^[A-Z0-9][A-Z0-9_-]{1,39}$'),
 name varchar(200) NOT NULL, description varchar(1000),
 status varchar(10) NOT NULL DEFAULT 'ACTIVE' CHECK(status IN ('ACTIVE','INACTIVE')),
 version bigint NOT NULL DEFAULT 0,
 created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(tenant_id,id), UNIQUE(tenant_id,code), parent_id uuid, FOREIGN KEY (tenant_id,parent_id) REFERENCES departments(tenant_id,id), CHECK (parent_id IS DISTINCT FROM id)
);

CREATE TABLE job_grades(
 id uuid PRIMARY KEY, tenant_id uuid NOT NULL REFERENCES tenants(id),
 code varchar(40) NOT NULL CHECK(code ~ '^[A-Z0-9][A-Z0-9_-]{1,39}$'),
 name varchar(200) NOT NULL, description varchar(1000),
 status varchar(10) NOT NULL DEFAULT 'ACTIVE' CHECK(status IN ('ACTIVE','INACTIVE')),
 version bigint NOT NULL DEFAULT 0,
 created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(tenant_id,id), UNIQUE(tenant_id,code), grade_level integer CHECK (grade_level >= 0)
);

CREATE TABLE designations(
 id uuid PRIMARY KEY, tenant_id uuid NOT NULL REFERENCES tenants(id),
 code varchar(40) NOT NULL CHECK(code ~ '^[A-Z0-9][A-Z0-9_-]{1,39}$'),
 name varchar(200) NOT NULL, description varchar(1000),
 status varchar(10) NOT NULL DEFAULT 'ACTIVE' CHECK(status IN ('ACTIVE','INACTIVE')),
 version bigint NOT NULL DEFAULT 0,
 created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(tenant_id,id), UNIQUE(tenant_id,code), job_grade_id uuid, FOREIGN KEY (tenant_id,job_grade_id) REFERENCES job_grades(tenant_id,id)
);

CREATE TABLE work_locations(
 id uuid PRIMARY KEY, tenant_id uuid NOT NULL REFERENCES tenants(id),
 code varchar(40) NOT NULL CHECK(code ~ '^[A-Z0-9][A-Z0-9_-]{1,39}$'),
 name varchar(200) NOT NULL, description varchar(1000),
 status varchar(10) NOT NULL DEFAULT 'ACTIVE' CHECK(status IN ('ACTIVE','INACTIVE')),
 version bigint NOT NULL DEFAULT 0,
 created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(tenant_id,id), UNIQUE(tenant_id,code), branch_id uuid NOT NULL, location_type varchar(30) NOT NULL DEFAULT 'OFFICE', FOREIGN KEY (tenant_id,branch_id) REFERENCES branches(tenant_id,id), UNIQUE(tenant_id,id,branch_id)
);

CREATE TABLE employment_types(
 id uuid PRIMARY KEY, tenant_id uuid NOT NULL REFERENCES tenants(id),
 code varchar(40) NOT NULL CHECK(code ~ '^[A-Z0-9][A-Z0-9_-]{1,39}$'),
 name varchar(200) NOT NULL, description varchar(1000),
 status varchar(10) NOT NULL DEFAULT 'ACTIVE' CHECK(status IN ('ACTIVE','INACTIVE')),
 version bigint NOT NULL DEFAULT 0,
 created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(tenant_id,id), UNIQUE(tenant_id,code), display_order integer NOT NULL DEFAULT 0
);

CREATE TABLE employee_categories(
 id uuid PRIMARY KEY, tenant_id uuid NOT NULL REFERENCES tenants(id),
 code varchar(40) NOT NULL CHECK(code ~ '^[A-Z0-9][A-Z0-9_-]{1,39}$'),
 name varchar(200) NOT NULL, description varchar(1000),
 status varchar(10) NOT NULL DEFAULT 'ACTIVE' CHECK(status IN ('ACTIVE','INACTIVE')),
 version bigint NOT NULL DEFAULT 0,
 created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(tenant_id,id), UNIQUE(tenant_id,code), display_order integer NOT NULL DEFAULT 0
);

CREATE TABLE department_scopes(
 tenant_id uuid NOT NULL, department_id uuid NOT NULL, branch_id uuid NOT NULL,
 PRIMARY KEY(tenant_id,department_id,branch_id),
 FOREIGN KEY(tenant_id,department_id) REFERENCES departments(tenant_id,id),
 FOREIGN KEY(tenant_id,branch_id) REFERENCES branches(tenant_id,id)
);
CREATE TABLE user_access_scopes(
 tenant_id uuid NOT NULL, membership_id uuid NOT NULL, branch_id uuid, legal_entity_id uuid,
 CHECK ((branch_id IS NULL) <> (legal_entity_id IS NULL)),
 UNIQUE NULLS NOT DISTINCT(tenant_id,membership_id,branch_id,legal_entity_id),
 FOREIGN KEY(tenant_id,membership_id) REFERENCES tenant_memberships(tenant_id,id),
 FOREIGN KEY(tenant_id,branch_id) REFERENCES branches(tenant_id,id),
 FOREIGN KEY(tenant_id,legal_entity_id) REFERENCES legal_entities(tenant_id,id)
);

-- No role is automatically granted to existing users.
-- These SELECT policies do not call has_permission, avoiding policy recursion.

ALTER TABLE roles ENABLE ROW LEVEL SECURITY;
ALTER TABLE roles FORCE ROW LEVEL SECURITY;
CREATE POLICY roles_read ON roles FOR SELECT USING(authenticated_tenant(tenant_id));
GRANT SELECT ON roles TO hrerp_app;

ALTER TABLE role_permissions ENABLE ROW LEVEL SECURITY;
ALTER TABLE role_permissions FORCE ROW LEVEL SECURITY;
CREATE POLICY role_permissions_read ON role_permissions FOR SELECT USING(authenticated_tenant(tenant_id));
GRANT SELECT ON role_permissions TO hrerp_app;

ALTER TABLE user_role_assignments ENABLE ROW LEVEL SECURITY;
ALTER TABLE user_role_assignments FORCE ROW LEVEL SECURITY;
CREATE POLICY user_role_assignments_read ON user_role_assignments FOR SELECT USING(authenticated_tenant(tenant_id));
GRANT SELECT ON user_role_assignments TO hrerp_app;

ALTER TABLE user_access_scopes ENABLE ROW LEVEL SECURITY;
ALTER TABLE user_access_scopes FORCE ROW LEVEL SECURITY;
CREATE POLICY user_access_scopes_read ON user_access_scopes FOR SELECT USING(authenticated_tenant(tenant_id));
GRANT SELECT ON user_access_scopes TO hrerp_app;

GRANT SELECT ON permissions TO hrerp_app;
CREATE FUNCTION has_permission(row_tenant uuid, requested_permission text) RETURNS boolean
LANGUAGE sql STABLE SECURITY INVOKER SET search_path=pg_catalog,public AS $$
 SELECT public.authenticated_tenant(row_tenant) AND EXISTS(
 SELECT 1 FROM public.user_role_assignments a
 JOIN public.tenant_memberships m ON m.id=a.membership_id AND m.tenant_id=a.tenant_id
 JOIN public.roles r ON r.id=a.role_id AND r.tenant_id=a.tenant_id AND r.status='ACTIVE'
 JOIN public.role_permissions p ON p.role_id=r.id AND p.tenant_id=r.tenant_id
 WHERE a.tenant_id=row_tenant AND m.status='ACTIVE' AND p.permission_code=requested_permission)
$$;
REVOKE ALL ON FUNCTION has_permission(uuid,text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION has_permission(uuid,text) TO hrerp_app;

ALTER TABLE legal_entities ENABLE ROW LEVEL SECURITY;
ALTER TABLE legal_entities FORCE ROW LEVEL SECURITY;
CREATE POLICY legal_entities_read ON legal_entities FOR SELECT USING(authenticated_tenant(tenant_id));
CREATE POLICY legal_entities_insert ON legal_entities FOR INSERT WITH CHECK(has_permission(tenant_id,'organization.manage'));
CREATE POLICY legal_entities_update ON legal_entities FOR UPDATE USING(has_permission(tenant_id,'organization.manage')) WITH CHECK(has_permission(tenant_id,'organization.manage'));
GRANT SELECT,INSERT,UPDATE ON legal_entities TO hrerp_app;

ALTER TABLE branches ENABLE ROW LEVEL SECURITY;
ALTER TABLE branches FORCE ROW LEVEL SECURITY;
CREATE POLICY branches_read ON branches FOR SELECT USING(authenticated_tenant(tenant_id));
CREATE POLICY branches_insert ON branches FOR INSERT WITH CHECK(has_permission(tenant_id,'organization.manage'));
CREATE POLICY branches_update ON branches FOR UPDATE USING(has_permission(tenant_id,'organization.manage')) WITH CHECK(has_permission(tenant_id,'organization.manage'));
GRANT SELECT,INSERT,UPDATE ON branches TO hrerp_app;

ALTER TABLE departments ENABLE ROW LEVEL SECURITY;
ALTER TABLE departments FORCE ROW LEVEL SECURITY;
CREATE POLICY departments_read ON departments FOR SELECT USING(authenticated_tenant(tenant_id));
CREATE POLICY departments_insert ON departments FOR INSERT WITH CHECK(has_permission(tenant_id,'organization.manage'));
CREATE POLICY departments_update ON departments FOR UPDATE USING(has_permission(tenant_id,'organization.manage')) WITH CHECK(has_permission(tenant_id,'organization.manage'));
GRANT SELECT,INSERT,UPDATE ON departments TO hrerp_app;

ALTER TABLE job_grades ENABLE ROW LEVEL SECURITY;
ALTER TABLE job_grades FORCE ROW LEVEL SECURITY;
CREATE POLICY job_grades_read ON job_grades FOR SELECT USING(authenticated_tenant(tenant_id));
CREATE POLICY job_grades_insert ON job_grades FOR INSERT WITH CHECK(has_permission(tenant_id,'organization.manage'));
CREATE POLICY job_grades_update ON job_grades FOR UPDATE USING(has_permission(tenant_id,'organization.manage')) WITH CHECK(has_permission(tenant_id,'organization.manage'));
GRANT SELECT,INSERT,UPDATE ON job_grades TO hrerp_app;

ALTER TABLE designations ENABLE ROW LEVEL SECURITY;
ALTER TABLE designations FORCE ROW LEVEL SECURITY;
CREATE POLICY designations_read ON designations FOR SELECT USING(authenticated_tenant(tenant_id));
CREATE POLICY designations_insert ON designations FOR INSERT WITH CHECK(has_permission(tenant_id,'organization.manage'));
CREATE POLICY designations_update ON designations FOR UPDATE USING(has_permission(tenant_id,'organization.manage')) WITH CHECK(has_permission(tenant_id,'organization.manage'));
GRANT SELECT,INSERT,UPDATE ON designations TO hrerp_app;

ALTER TABLE work_locations ENABLE ROW LEVEL SECURITY;
ALTER TABLE work_locations FORCE ROW LEVEL SECURITY;
CREATE POLICY work_locations_read ON work_locations FOR SELECT USING(authenticated_tenant(tenant_id));
CREATE POLICY work_locations_insert ON work_locations FOR INSERT WITH CHECK(has_permission(tenant_id,'organization.manage'));
CREATE POLICY work_locations_update ON work_locations FOR UPDATE USING(has_permission(tenant_id,'organization.manage')) WITH CHECK(has_permission(tenant_id,'organization.manage'));
GRANT SELECT,INSERT,UPDATE ON work_locations TO hrerp_app;

ALTER TABLE employment_types ENABLE ROW LEVEL SECURITY;
ALTER TABLE employment_types FORCE ROW LEVEL SECURITY;
CREATE POLICY employment_types_read ON employment_types FOR SELECT USING(authenticated_tenant(tenant_id));
CREATE POLICY employment_types_insert ON employment_types FOR INSERT WITH CHECK(has_permission(tenant_id,'organization.manage'));
CREATE POLICY employment_types_update ON employment_types FOR UPDATE USING(has_permission(tenant_id,'organization.manage')) WITH CHECK(has_permission(tenant_id,'organization.manage'));
GRANT SELECT,INSERT,UPDATE ON employment_types TO hrerp_app;

ALTER TABLE employee_categories ENABLE ROW LEVEL SECURITY;
ALTER TABLE employee_categories FORCE ROW LEVEL SECURITY;
CREATE POLICY employee_categories_read ON employee_categories FOR SELECT USING(authenticated_tenant(tenant_id));
CREATE POLICY employee_categories_insert ON employee_categories FOR INSERT WITH CHECK(has_permission(tenant_id,'organization.manage'));
CREATE POLICY employee_categories_update ON employee_categories FOR UPDATE USING(has_permission(tenant_id,'organization.manage')) WITH CHECK(has_permission(tenant_id,'organization.manage'));
GRANT SELECT,INSERT,UPDATE ON employee_categories TO hrerp_app;

ALTER TABLE department_scopes ENABLE ROW LEVEL SECURITY;
ALTER TABLE department_scopes FORCE ROW LEVEL SECURITY;
CREATE POLICY department_scopes_read ON department_scopes FOR SELECT USING(authenticated_tenant(tenant_id));
CREATE POLICY department_scopes_insert ON department_scopes FOR INSERT WITH CHECK(has_permission(tenant_id,'organization.manage'));
CREATE POLICY department_scopes_update ON department_scopes FOR UPDATE USING(has_permission(tenant_id,'organization.manage')) WITH CHECK(has_permission(tenant_id,'organization.manage'));
GRANT SELECT,INSERT,UPDATE ON department_scopes TO hrerp_app;

-- Scope-aware business actions can append audit records, but never rewrite/delete them.
DROP POLICY audit_isolation ON audit_logs;
CREATE POLICY audit_read ON audit_logs FOR SELECT USING(authorized_tenant(tenant_id));
CREATE POLICY audit_insert ON audit_logs FOR INSERT WITH CHECK(
 authenticated_tenant(tenant_id) AND actor_id IN (SELECT user_id FROM tenant_memberships WHERE tenant_id=audit_logs.tenant_id AND status='ACTIVE')
);

