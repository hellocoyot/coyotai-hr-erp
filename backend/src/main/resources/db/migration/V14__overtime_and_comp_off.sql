INSERT INTO permissions(code,module) VALUES
 ('overtime.view','overtime'),('overtime.configuration.manage','overtime'),('ess.overtime.view','overtime'),('ess.overtime.apply','overtime');
CREATE TABLE overtime_policies(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL REFERENCES tenants(id),code varchar(40) NOT NULL,name varchar(200) NOT NULL,
 latest_version integer NOT NULL,UNIQUE(tenant_id,id),UNIQUE(tenant_id,code)
);
CREATE TABLE overtime_policy_versions(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,policy_id uuid NOT NULL,version integer NOT NULL,
 effective_from date NOT NULL,configuration jsonb NOT NULL,UNIQUE(tenant_id,id),UNIQUE(tenant_id,policy_id,version),
 FOREIGN KEY(tenant_id,policy_id) REFERENCES overtime_policies(tenant_id,id)
);
CREATE TABLE overtime_requests(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,employee_id uuid NOT NULL,schedule_id uuid NOT NULL,record_id uuid NOT NULL,
 policy_version_id uuid NOT NULL,request_key uuid NOT NULL,requested_minutes integer NOT NULL CHECK(requested_minutes>0),
 compensation varchar(20) NOT NULL CHECK(compensation IN ('OVERTIME','COMP_OFF')),reason varchar(1000) NOT NULL,
 status varchar(20) NOT NULL CHECK(status IN ('PENDING','APPROVED','REJECTED')),created_by uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(tenant_id,id),UNIQUE(tenant_id,employee_id,request_key),
 FOREIGN KEY(tenant_id,employee_id) REFERENCES employees(tenant_id,id),FOREIGN KEY(tenant_id,schedule_id) REFERENCES employee_shift_occurrences(tenant_id,id),
 FOREIGN KEY(tenant_id,record_id) REFERENCES attendance_daily_records(tenant_id,id),FOREIGN KEY(tenant_id,policy_version_id) REFERENCES overtime_policy_versions(tenant_id,id),
 FOREIGN KEY(tenant_id,created_by) REFERENCES tenant_memberships(tenant_id,user_id)
);
CREATE UNIQUE INDEX overtime_pending_work_idx ON overtime_requests(tenant_id,schedule_id) WHERE status='PENDING';
CREATE TABLE overtime_approved_records(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,request_id uuid NOT NULL,schedule_id uuid NOT NULL,record_id uuid NOT NULL,
 approved_minutes integer NOT NULL,compensation varchar(20) NOT NULL,approved_by uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(tenant_id,id),UNIQUE(tenant_id,request_id),UNIQUE(tenant_id,schedule_id),
 FOREIGN KEY(tenant_id,request_id) REFERENCES overtime_requests(tenant_id,id),FOREIGN KEY(tenant_id,schedule_id) REFERENCES employee_shift_occurrences(tenant_id,id),
 FOREIGN KEY(tenant_id,record_id) REFERENCES attendance_daily_records(tenant_id,id),FOREIGN KEY(tenant_id,approved_by) REFERENCES tenant_memberships(tenant_id,user_id)
);
CREATE TABLE comp_off_credits(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,approved_record_id uuid NOT NULL,days numeric(12,4) NOT NULL CHECK(days>0),
 event_key varchar(200) NOT NULL,UNIQUE(tenant_id,approved_record_id),UNIQUE(tenant_id,event_key),
 FOREIGN KEY(tenant_id,approved_record_id) REFERENCES overtime_approved_records(tenant_id,id),
 FOREIGN KEY(tenant_id,event_key) REFERENCES leave_ledger_entries(tenant_id,event_key)
);
DO $$ DECLARE tab text; BEGIN
 FOREACH tab IN ARRAY ARRAY['overtime_policies','overtime_policy_versions'] LOOP
  EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY',tab);EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY',tab);
  EXECUTE format('CREATE POLICY overtime_policy_read ON %I FOR SELECT USING(authenticated_tenant(tenant_id) AND (has_permission(tenant_id,''overtime.view'') OR has_permission(tenant_id,''ess.overtime.view'') OR has_permission(tenant_id,''workflow.view'')))',tab);
  EXECUTE format('CREATE POLICY overtime_policy_insert ON %I FOR INSERT WITH CHECK(has_permission(tenant_id,''overtime.configuration.manage'') AND time_scope(tenant_id,NULL,NULL))',tab);
  EXECUTE format('GRANT SELECT,INSERT ON %I TO hrerp_app',tab);
 END LOOP;
 FOREACH tab IN ARRAY ARRAY['overtime_requests','overtime_approved_records'] LOOP
  EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY',tab);EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY',tab);
  EXECUTE format('CREATE POLICY overtime_record_read ON %I FOR SELECT USING(authenticated_tenant(tenant_id) AND EXISTS(SELECT 1 FROM employee_shift_occurrences s WHERE s.tenant_id=%I.tenant_id AND s.id=%I.schedule_id))',tab,tab,tab);
  EXECUTE format('GRANT SELECT,INSERT ON %I TO hrerp_app',tab);
 END LOOP;
END $$;
CREATE POLICY overtime_policy_update ON overtime_policies FOR UPDATE USING(has_permission(tenant_id,'overtime.configuration.manage') AND time_scope(tenant_id,NULL,NULL)) WITH CHECK(authenticated_tenant(tenant_id));
GRANT UPDATE ON overtime_policies TO hrerp_app;
CREATE POLICY overtime_request_insert ON overtime_requests FOR INSERT WITH CHECK(has_permission(tenant_id,'ess.overtime.apply') AND own_employee(tenant_id,employee_id));
CREATE POLICY overtime_request_update ON overtime_requests FOR UPDATE USING(has_permission(tenant_id,'workflow.act')) WITH CHECK(authenticated_tenant(tenant_id));
GRANT UPDATE ON overtime_requests TO hrerp_app;
CREATE POLICY overtime_approved_insert ON overtime_approved_records FOR INSERT WITH CHECK(has_permission(tenant_id,'workflow.act'));
ALTER TABLE comp_off_credits ENABLE ROW LEVEL SECURITY;ALTER TABLE comp_off_credits FORCE ROW LEVEL SECURITY;
CREATE POLICY comp_off_read ON comp_off_credits FOR SELECT USING(EXISTS(SELECT 1 FROM overtime_approved_records a WHERE a.tenant_id=comp_off_credits.tenant_id AND a.id=approved_record_id));
CREATE POLICY comp_off_insert ON comp_off_credits FOR INSERT WITH CHECK(has_permission(tenant_id,'workflow.act'));
GRANT SELECT,INSERT ON comp_off_credits TO hrerp_app;
CREATE POLICY overtime_schedule_read ON employee_shift_occurrences FOR SELECT USING(authenticated_tenant(tenant_id) AND ((has_permission(tenant_id,'overtime.view') AND time_scope(tenant_id,branch_id,legal_entity_id)) OR (has_permission(tenant_id,'ess.overtime.view') AND own_employee(tenant_id,employee_id))));
CREATE POLICY overtime_snapshot_read ON attendance_period_snapshots FOR SELECT USING(authenticated_tenant(tenant_id) AND EXISTS(SELECT 1 FROM employee_shift_occurrences s WHERE s.tenant_id=attendance_period_snapshots.tenant_id AND s.id=schedule_id));
CREATE POLICY overtime_notification_insert ON notifications FOR INSERT WITH CHECK(authenticated_tenant(tenant_id) AND has_permission(tenant_id,'ess.overtime.apply'));
