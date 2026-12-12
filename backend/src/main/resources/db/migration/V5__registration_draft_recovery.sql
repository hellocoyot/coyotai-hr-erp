CREATE TABLE employee_registration_drafts(
 tenant_id uuid NOT NULL, employee_id uuid NOT NULL, employment_fields jsonb NOT NULL,
 PRIMARY KEY(tenant_id,employee_id), FOREIGN KEY(tenant_id,employee_id) REFERENCES employees(tenant_id,id),
 CHECK(jsonb_typeof(employment_fields)='object')
);
ALTER TABLE employee_registration_drafts ENABLE ROW LEVEL SECURITY;
ALTER TABLE employee_registration_drafts FORCE ROW LEVEL SECURITY;
CREATE POLICY draft_read ON employee_registration_drafts FOR SELECT USING(has_permission(tenant_id,'employee.profile.view'));
CREATE POLICY draft_insert ON employee_registration_drafts FOR INSERT WITH CHECK(has_permission(tenant_id,'employee.profile.create'));
CREATE POLICY draft_delete ON employee_registration_drafts FOR DELETE USING(has_permission(tenant_id,'employee.profile.update'));
GRANT SELECT,INSERT,DELETE ON employee_registration_drafts TO hrerp_app;
