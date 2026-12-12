CREATE TABLE payroll_runs(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,period_id uuid NOT NULL,legal_entity_id uuid NOT NULL,request_key uuid NOT NULL,
 status varchar(20) NOT NULL CHECK(status IN('DRAFT','CALCULATED','PENDING','APPROVED','REJECTED','FINALIZED')),
 current_revision integer NOT NULL DEFAULT 0,version bigint NOT NULL DEFAULT 0,created_by uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),finalized_at timestamptz,
 UNIQUE(tenant_id,id),UNIQUE(tenant_id,period_id),UNIQUE(tenant_id,request_key),
 FOREIGN KEY(tenant_id,period_id) REFERENCES payroll_periods(tenant_id,id),FOREIGN KEY(tenant_id,legal_entity_id) REFERENCES legal_entities(tenant_id,id),
 FOREIGN KEY(tenant_id,created_by) REFERENCES tenant_memberships(tenant_id,user_id)
);
CREATE TABLE payroll_run_versions(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,run_id uuid NOT NULL,revision integer NOT NULL,source_hash varchar(64) NOT NULL,
 snapshot jsonb NOT NULL,created_by uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(tenant_id,id),UNIQUE(tenant_id,run_id,revision),FOREIGN KEY(tenant_id,run_id) REFERENCES payroll_runs(tenant_id,id),
 FOREIGN KEY(tenant_id,created_by) REFERENCES tenant_memberships(tenant_id,user_id)
);
CREATE TABLE payroll_inputs(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,period_id uuid NOT NULL,employee_id uuid NOT NULL,component_version_id uuid NOT NULL,
 legal_entity_id uuid NOT NULL,branch_id uuid NOT NULL,amount numeric(18,4) NOT NULL CHECK(amount>0),reason varchar(1000) NOT NULL,request_key uuid NOT NULL,
 status varchar(20) NOT NULL CHECK(status IN('PENDING','APPROVED','REJECTED')),consumed_run_id uuid,created_by uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(tenant_id,id),UNIQUE(tenant_id,request_key),FOREIGN KEY(tenant_id,period_id) REFERENCES payroll_periods(tenant_id,id),
 FOREIGN KEY(tenant_id,employee_id) REFERENCES employees(tenant_id,id),FOREIGN KEY(tenant_id,component_version_id) REFERENCES payroll_definition_versions(tenant_id,id),
 FOREIGN KEY(tenant_id,legal_entity_id) REFERENCES legal_entities(tenant_id,id),FOREIGN KEY(tenant_id,branch_id) REFERENCES branches(tenant_id,id),
 FOREIGN KEY(tenant_id,consumed_run_id) REFERENCES payroll_runs(tenant_id,id),FOREIGN KEY(tenant_id,created_by) REFERENCES tenant_memberships(tenant_id,user_id)
);
CREATE INDEX payroll_input_period_idx ON payroll_inputs(tenant_id,period_id,employee_id);

ALTER TABLE payroll_runs ENABLE ROW LEVEL SECURITY;ALTER TABLE payroll_runs FORCE ROW LEVEL SECURITY;
CREATE POLICY payroll_run_read ON payroll_runs FOR SELECT USING(time_scope(tenant_id,NULL,legal_entity_id) AND (has_permission(tenant_id,'payroll.run.review') OR has_permission(tenant_id,'payroll.input.manage') OR has_permission(tenant_id,'payroll.run.calculate') OR has_permission(tenant_id,'payroll.run.finalize') OR has_permission(tenant_id,'payroll.payslip.generate') OR has_permission(tenant_id,'payroll.payment.view') OR has_permission(tenant_id,'payroll.report.view')));
CREATE POLICY payroll_run_insert ON payroll_runs FOR INSERT WITH CHECK(time_scope(tenant_id,NULL,legal_entity_id) AND has_permission(tenant_id,'payroll.run.create') AND status='DRAFT');
CREATE POLICY payroll_run_update ON payroll_runs FOR UPDATE USING(time_scope(tenant_id,NULL,legal_entity_id) AND (has_permission(tenant_id,'payroll.run.calculate') OR has_permission(tenant_id,'payroll.run.approve') OR has_permission(tenant_id,'payroll.run.finalize'))) WITH CHECK(authenticated_tenant(tenant_id));
GRANT SELECT,INSERT,UPDATE ON payroll_runs TO hrerp_app;
ALTER TABLE payroll_run_versions ENABLE ROW LEVEL SECURITY;ALTER TABLE payroll_run_versions FORCE ROW LEVEL SECURITY;
CREATE POLICY payroll_revision_read ON payroll_run_versions FOR SELECT USING(EXISTS(SELECT 1 FROM payroll_runs r WHERE r.tenant_id=payroll_run_versions.tenant_id AND r.id=run_id));
CREATE POLICY payroll_revision_insert ON payroll_run_versions FOR INSERT WITH CHECK(authenticated_tenant(tenant_id) AND has_permission(tenant_id,'payroll.run.calculate') AND EXISTS(SELECT 1 FROM payroll_runs r WHERE r.tenant_id=payroll_run_versions.tenant_id AND r.id=run_id AND r.status NOT IN('PENDING','FINALIZED')));
GRANT SELECT,INSERT ON payroll_run_versions TO hrerp_app;
ALTER TABLE payroll_inputs ENABLE ROW LEVEL SECURITY;ALTER TABLE payroll_inputs FORCE ROW LEVEL SECURITY;
CREATE POLICY payroll_input_read ON payroll_inputs FOR SELECT USING(time_scope(tenant_id,branch_id,legal_entity_id) AND (has_permission(tenant_id,'payroll.input.manage') OR has_permission(tenant_id,'payroll.input.approve') OR has_permission(tenant_id,'payroll.run.calculate') OR has_permission(tenant_id,'payroll.run.review')));
CREATE POLICY payroll_input_insert ON payroll_inputs FOR INSERT WITH CHECK(time_scope(tenant_id,branch_id,legal_entity_id) AND has_permission(tenant_id,'payroll.input.manage') AND status='PENDING');
CREATE POLICY payroll_input_update ON payroll_inputs FOR UPDATE USING(time_scope(tenant_id,branch_id,legal_entity_id) AND (has_permission(tenant_id,'payroll.input.approve') OR has_permission(tenant_id,'payroll.run.finalize'))) WITH CHECK(authenticated_tenant(tenant_id));
GRANT SELECT,INSERT,UPDATE(status,consumed_run_id) ON payroll_inputs TO hrerp_app;

CREATE FUNCTION protect_finalized_payroll() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF TG_TABLE_NAME='payroll_runs' THEN
  IF OLD.status='FINALIZED' THEN RAISE EXCEPTION 'Finalized payroll is immutable'; END IF;
 ELSIF TG_TABLE_NAME='payroll_inputs' THEN
  IF OLD.consumed_run_id IS NOT NULL OR EXISTS(SELECT 1 FROM payroll_runs r WHERE r.tenant_id=NEW.tenant_id AND r.period_id=NEW.period_id AND r.status='FINALIZED') THEN RAISE EXCEPTION 'Processed payroll input is immutable'; END IF;
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER finalized_payroll_guard BEFORE UPDATE ON payroll_runs FOR EACH ROW EXECUTE FUNCTION protect_finalized_payroll();
CREATE TRIGGER processed_payroll_input_guard BEFORE UPDATE ON payroll_inputs FOR EACH ROW EXECUTE FUNCTION protect_finalized_payroll();

-- Read only bridges into existing source stores; no payroll mutation privilege on attendance/leave.
CREATE POLICY payroll_schedule_read ON employee_shift_occurrences FOR SELECT USING(has_permission(tenant_id,'payroll.run.calculate') AND time_scope(tenant_id,branch_id,legal_entity_id));
CREATE POLICY payroll_attendance_read ON attendance_daily_records FOR SELECT USING(has_permission(tenant_id,'payroll.run.calculate') AND EXISTS(SELECT 1 FROM employee_shift_occurrences s WHERE s.tenant_id=attendance_daily_records.tenant_id AND s.id=schedule_id AND time_scope(s.tenant_id,s.branch_id,s.legal_entity_id)));
CREATE POLICY payroll_attendance_period_read ON attendance_periods FOR SELECT USING(has_permission(tenant_id,'payroll.run.calculate') AND time_scope(tenant_id,NULL,legal_entity_id));
CREATE POLICY payroll_attendance_snapshot_read ON attendance_period_snapshots FOR SELECT USING(has_permission(tenant_id,'payroll.run.calculate') AND EXISTS(SELECT 1 FROM employee_shift_occurrences s WHERE s.tenant_id=attendance_period_snapshots.tenant_id AND s.id=schedule_id AND time_scope(s.tenant_id,s.branch_id,s.legal_entity_id)));
CREATE POLICY payroll_leave_read ON leave_requests FOR SELECT USING(has_permission(tenant_id,'payroll.run.calculate') AND time_scope(tenant_id,branch_id,legal_entity_id));
CREATE POLICY payroll_leave_day_read ON leave_request_days FOR SELECT USING(has_permission(tenant_id,'payroll.run.calculate') AND EXISTS(SELECT 1 FROM leave_requests r WHERE r.tenant_id=leave_request_days.tenant_id AND r.id=request_id));
CREATE POLICY payroll_leave_type_read ON leave_types FOR SELECT USING(authenticated_tenant(tenant_id) AND has_permission(tenant_id,'payroll.run.calculate'));
CREATE POLICY payroll_overtime_read ON overtime_approved_records FOR SELECT USING(has_permission(tenant_id,'payroll.run.calculate') AND EXISTS(SELECT 1 FROM employee_shift_occurrences s WHERE s.tenant_id=overtime_approved_records.tenant_id AND s.id=schedule_id AND time_scope(s.tenant_id,s.branch_id,s.legal_entity_id)));
CREATE POLICY payroll_input_notification_insert ON notifications FOR INSERT WITH CHECK(authenticated_tenant(tenant_id) AND has_permission(tenant_id,'payroll.input.manage'));

