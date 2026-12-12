ALTER TABLE employee_shift_occurrences ADD COLUMN status varchar(20) NOT NULL DEFAULT 'ACTIVE' CHECK(status IN ('ACTIVE','CANCELLED'));
ALTER TABLE employee_shift_occurrences DROP CONSTRAINT employee_shift_occurrences_tenant_id_employee_id_work_date_key;
CREATE UNIQUE INDEX one_active_employee_schedule_idx ON employee_shift_occurrences(tenant_id,employee_id,work_date) WHERE status='ACTIVE';
CREATE POLICY cancel_open_schedule ON employee_shift_occurrences FOR UPDATE USING(has_permission(tenant_id,'time.schedule.manage') AND time_scope(tenant_id,branch_id,legal_entity_id)) WITH CHECK(authenticated_tenant(tenant_id));
GRANT UPDATE(status) ON employee_shift_occurrences TO hrerp_app;
CREATE TRIGGER protect_schedule_status BEFORE UPDATE OF status ON employee_shift_occurrences FOR EACH ROW EXECUTE FUNCTION protect_finalized_time();
CREATE TABLE time_schedule_actions(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,schedule_id uuid NOT NULL,action varchar(30) NOT NULL,
 reason varchar(1000) NOT NULL,actor_id uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),
 FOREIGN KEY(tenant_id,schedule_id) REFERENCES employee_shift_occurrences(tenant_id,id),
 FOREIGN KEY(tenant_id,actor_id) REFERENCES tenant_memberships(tenant_id,user_id)
);
ALTER TABLE time_schedule_actions ENABLE ROW LEVEL SECURITY;ALTER TABLE time_schedule_actions FORCE ROW LEVEL SECURITY;
CREATE POLICY schedule_action_read ON time_schedule_actions FOR SELECT USING(EXISTS(SELECT 1 FROM employee_shift_occurrences s WHERE s.tenant_id=time_schedule_actions.tenant_id AND s.id=schedule_id));
CREATE POLICY schedule_action_insert ON time_schedule_actions FOR INSERT WITH CHECK(has_permission(tenant_id,'time.schedule.manage') AND EXISTS(SELECT 1 FROM employee_shift_occurrences s WHERE s.tenant_id=time_schedule_actions.tenant_id AND s.id=schedule_id));
GRANT SELECT,INSERT ON time_schedule_actions TO hrerp_app;
CREATE POLICY historical_leave_ledger_read ON leave_ledger_entries FOR SELECT USING(authenticated_tenant(tenant_id) AND (has_permission(tenant_id,'leave.view') OR has_permission(tenant_id,'workflow.view')) AND EXISTS(
 SELECT 1 FROM leave_requests r WHERE r.tenant_id=leave_ledger_entries.tenant_id AND r.id=request_id AND r.employee_id=leave_ledger_entries.employee_id AND time_scope(r.tenant_id,r.branch_id,r.legal_entity_id)));
