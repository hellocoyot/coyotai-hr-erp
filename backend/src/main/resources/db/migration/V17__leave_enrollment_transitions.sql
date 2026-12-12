ALTER TABLE employee_leave_enrollments ADD COLUMN version bigint NOT NULL DEFAULT 0;
CREATE POLICY enrollment_close ON employee_leave_enrollments FOR UPDATE USING(has_permission(tenant_id,'leave.configuration.manage') AND leave_employee_scope(tenant_id,employee_id)) WITH CHECK(authenticated_tenant(tenant_id));
GRANT UPDATE(to_date,version) ON employee_leave_enrollments TO hrerp_app;
CREATE TABLE leave_enrollment_actions(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,enrollment_id uuid NOT NULL,previous_to date NOT NULL,new_to date NOT NULL,
 reason varchar(1000) NOT NULL,actor_id uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),
 FOREIGN KEY(tenant_id,enrollment_id) REFERENCES employee_leave_enrollments(tenant_id,id),
 FOREIGN KEY(tenant_id,actor_id) REFERENCES tenant_memberships(tenant_id,user_id)
);
ALTER TABLE leave_enrollment_actions ENABLE ROW LEVEL SECURITY;ALTER TABLE leave_enrollment_actions FORCE ROW LEVEL SECURITY;
CREATE POLICY enrollment_action_read ON leave_enrollment_actions FOR SELECT USING(EXISTS(SELECT 1 FROM employee_leave_enrollments e WHERE e.tenant_id=leave_enrollment_actions.tenant_id AND e.id=enrollment_id));
CREATE POLICY enrollment_action_insert ON leave_enrollment_actions FOR INSERT WITH CHECK(has_permission(tenant_id,'leave.configuration.manage') AND EXISTS(SELECT 1 FROM employee_leave_enrollments e WHERE e.tenant_id=leave_enrollment_actions.tenant_id AND e.id=enrollment_id));
GRANT SELECT,INSERT ON leave_enrollment_actions TO hrerp_app;
