INSERT INTO permissions(code,module) VALUES
 ('leave.view','leave'),('leave.configuration.manage','leave'),('leave.balance.adjust','leave'),('leave.accrue','leave'),
 ('leave.export','leave'),('ess.leave.view','leave'),('ess.leave.apply','leave');
CREATE TABLE leave_types(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL REFERENCES tenants(id),code varchar(40) NOT NULL,name varchar(200) NOT NULL,
 paid boolean NOT NULL,balance_tracked boolean NOT NULL,allow_half_day boolean NOT NULL,
 status varchar(10) NOT NULL DEFAULT 'ACTIVE' CHECK(status IN ('ACTIVE','INACTIVE')),
 UNIQUE(tenant_id,id),UNIQUE(tenant_id,code)
);
CREATE TABLE leave_policies(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,code varchar(40) NOT NULL,name varchar(200) NOT NULL,
 leave_type_id uuid NOT NULL,latest_version integer NOT NULL,status varchar(10) NOT NULL DEFAULT 'ACTIVE',
 UNIQUE(tenant_id,id),UNIQUE(tenant_id,code),FOREIGN KEY(tenant_id,leave_type_id) REFERENCES leave_types(tenant_id,id)
);
CREATE TABLE leave_policy_versions(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,policy_id uuid NOT NULL,version integer NOT NULL,effective_from date NOT NULL,
 configuration jsonb NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(tenant_id,id),UNIQUE(tenant_id,policy_id,version),FOREIGN KEY(tenant_id,policy_id) REFERENCES leave_policies(tenant_id,id)
);
CREATE TABLE employee_leave_enrollments(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,employee_id uuid NOT NULL,leave_type_id uuid NOT NULL,policy_version_id uuid NOT NULL,
 from_date date NOT NULL,to_date date NOT NULL,CHECK(to_date>=from_date),
 UNIQUE(tenant_id,id),UNIQUE(tenant_id,employee_id,leave_type_id,from_date),
 FOREIGN KEY(tenant_id,employee_id) REFERENCES employees(tenant_id,id),FOREIGN KEY(tenant_id,leave_type_id) REFERENCES leave_types(tenant_id,id),
 FOREIGN KEY(tenant_id,policy_version_id) REFERENCES leave_policy_versions(tenant_id,id)
);
CREATE TABLE leave_requests(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,employee_id uuid NOT NULL,leave_type_id uuid NOT NULL,policy_version_id uuid NOT NULL,
 request_key uuid NOT NULL,branch_id uuid NOT NULL,legal_entity_id uuid NOT NULL,from_date date NOT NULL,to_date date NOT NULL,units numeric(12,4) NOT NULL CHECK(units>0),
 reason varchar(1000) NOT NULL,status varchar(20) NOT NULL CHECK(status IN ('DRAFT','PENDING_APPROVAL','APPROVED','REJECTED','CANCELLED')),
 version bigint NOT NULL DEFAULT 0,created_by uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(tenant_id,id),UNIQUE(tenant_id,employee_id,request_key),CHECK(to_date>=from_date),
 FOREIGN KEY(tenant_id,employee_id) REFERENCES employees(tenant_id,id),FOREIGN KEY(tenant_id,leave_type_id) REFERENCES leave_types(tenant_id,id),
 FOREIGN KEY(tenant_id,policy_version_id) REFERENCES leave_policy_versions(tenant_id,id),FOREIGN KEY(tenant_id,created_by) REFERENCES tenant_memberships(tenant_id,user_id),
 FOREIGN KEY(tenant_id,branch_id) REFERENCES branches(tenant_id,id),FOREIGN KEY(tenant_id,legal_entity_id) REFERENCES legal_entities(tenant_id,id)
);
CREATE TABLE leave_request_days(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,request_id uuid NOT NULL,schedule_id uuid NOT NULL,work_date date NOT NULL,
 units numeric(5,4) NOT NULL CHECK(units IN (0,0.5,1)),session varchar(10) NOT NULL CHECK(session IN ('FULL','AM','PM')),
 day_type varchar(20) NOT NULL,UNIQUE(tenant_id,request_id,work_date),
 FOREIGN KEY(tenant_id,request_id) REFERENCES leave_requests(tenant_id,id),FOREIGN KEY(tenant_id,schedule_id) REFERENCES employee_shift_occurrences(tenant_id,id)
);
CREATE TABLE leave_cancellation_requests(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,request_id uuid NOT NULL,reason varchar(1000) NOT NULL,
 status varchar(20) NOT NULL CHECK(status IN ('PENDING','APPROVED','REJECTED')),created_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(tenant_id,id),FOREIGN KEY(tenant_id,request_id) REFERENCES leave_requests(tenant_id,id)
);
CREATE UNIQUE INDEX leave_cancellation_pending_idx ON leave_cancellation_requests(tenant_id,request_id) WHERE status='PENDING';
CREATE TABLE leave_ledger_entries(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,employee_id uuid NOT NULL,leave_type_id uuid NOT NULL,leave_year integer NOT NULL,
 policy_version_id uuid NOT NULL,request_id uuid,event_key varchar(200) NOT NULL,event_type varchar(40) NOT NULL,
 balance_delta numeric(12,4) NOT NULL,reserved_delta numeric(12,4) NOT NULL,reason varchar(1000) NOT NULL,
 actor_id uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(tenant_id,event_key),FOREIGN KEY(tenant_id,employee_id) REFERENCES employees(tenant_id,id),
 FOREIGN KEY(tenant_id,leave_type_id) REFERENCES leave_types(tenant_id,id),FOREIGN KEY(tenant_id,policy_version_id) REFERENCES leave_policy_versions(tenant_id,id),
 FOREIGN KEY(tenant_id,request_id) REFERENCES leave_requests(tenant_id,id),FOREIGN KEY(tenant_id,actor_id) REFERENCES tenant_memberships(tenant_id,user_id)
);
CREATE INDEX leave_balance_idx ON leave_ledger_entries(tenant_id,employee_id,leave_type_id,leave_year);
DO $$ DECLARE tab text; BEGIN
 FOREACH tab IN ARRAY ARRAY['leave_types','leave_policies','leave_policy_versions'] LOOP
  EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY',tab);EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY',tab);
  EXECUTE format('CREATE POLICY leave_config_read ON %I FOR SELECT USING(authenticated_tenant(tenant_id) AND (has_permission(tenant_id,''leave.view'') OR has_permission(tenant_id,''ess.leave.view'') OR has_permission(tenant_id,''workflow.view'')))',tab);
  EXECUTE format('CREATE POLICY leave_config_insert ON %I FOR INSERT WITH CHECK(has_permission(tenant_id,''leave.configuration.manage'') AND time_scope(tenant_id,NULL,NULL))',tab);
  EXECUTE format('GRANT SELECT,INSERT ON %I TO hrerp_app',tab);
 END LOOP;
 FOREACH tab IN ARRAY ARRAY['leave_types','leave_policies'] LOOP
  EXECUTE format('CREATE POLICY leave_config_update ON %I FOR UPDATE USING(has_permission(tenant_id,''leave.configuration.manage'') AND time_scope(tenant_id,NULL,NULL)) WITH CHECK(authenticated_tenant(tenant_id))',tab);
  EXECUTE format('GRANT UPDATE ON %I TO hrerp_app',tab);
 END LOOP;
END $$;
-- Employee business tables retain their established permissions. Leave services reuse
-- the employee profile scope and ESS own-profile link; no broad identity SELECT is added.
CREATE FUNCTION leave_employee_scope(t uuid,e uuid) RETURNS boolean LANGUAGE sql STABLE SECURITY INVOKER SET search_path=pg_catalog,public AS $$
 SELECT EXISTS(SELECT 1 FROM public.employee_assignments a JOIN public.employee_employments em ON em.tenant_id=a.tenant_id AND em.id=a.employment_id
 WHERE a.tenant_id=t AND a.employee_id=e AND a.effective_to IS NULL AND em.effective_to IS NULL AND public.time_scope(t,a.branch_id,em.legal_entity_id))
$$;
REVOKE ALL ON FUNCTION leave_employee_scope(uuid,uuid) FROM PUBLIC;GRANT EXECUTE ON FUNCTION leave_employee_scope(uuid,uuid) TO hrerp_app;
DO $$ DECLARE tab text; BEGIN
 FOREACH tab IN ARRAY ARRAY['employee_leave_enrollments','leave_ledger_entries'] LOOP
  EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY',tab);EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY',tab);
  EXECUTE format('CREATE POLICY leave_employee_read ON %I FOR SELECT USING(authenticated_tenant(tenant_id) AND ((own_employee(tenant_id,employee_id) AND has_permission(tenant_id,''ess.leave.view'')) OR ((has_permission(tenant_id,''leave.view'') OR has_permission(tenant_id,''workflow.view'')) AND leave_employee_scope(tenant_id,employee_id))))',tab);
  EXECUTE format('GRANT SELECT,INSERT ON %I TO hrerp_app',tab);
 END LOOP;
END $$;
ALTER TABLE leave_requests ENABLE ROW LEVEL SECURITY;ALTER TABLE leave_requests FORCE ROW LEVEL SECURITY;
CREATE POLICY leave_request_read ON leave_requests FOR SELECT USING(authenticated_tenant(tenant_id) AND ((has_permission(tenant_id,'ess.leave.view') AND own_employee(tenant_id,employee_id)) OR ((has_permission(tenant_id,'leave.view') OR has_permission(tenant_id,'workflow.view')) AND time_scope(tenant_id,branch_id,legal_entity_id))));
GRANT SELECT,INSERT ON leave_requests TO hrerp_app;
CREATE POLICY enrollment_insert ON employee_leave_enrollments FOR INSERT WITH CHECK(has_permission(tenant_id,'leave.configuration.manage'));
CREATE POLICY leave_request_insert ON leave_requests FOR INSERT WITH CHECK(has_permission(tenant_id,'ess.leave.apply') AND own_employee(tenant_id,employee_id));
CREATE POLICY leave_request_update ON leave_requests FOR UPDATE USING(authenticated_tenant(tenant_id) AND (has_permission(tenant_id,'workflow.act') OR (own_employee(tenant_id,employee_id) AND has_permission(tenant_id,'ess.leave.apply')))) WITH CHECK(authenticated_tenant(tenant_id));
GRANT UPDATE ON leave_requests TO hrerp_app;
CREATE POLICY ledger_insert ON leave_ledger_entries FOR INSERT WITH CHECK(authenticated_tenant(tenant_id) AND (
 has_permission(tenant_id,'leave.balance.adjust') OR has_permission(tenant_id,'leave.accrue') OR has_permission(tenant_id,'workflow.act') OR (own_employee(tenant_id,employee_id) AND has_permission(tenant_id,'ess.leave.apply'))));
DO $$ DECLARE tab text; BEGIN
 FOREACH tab IN ARRAY ARRAY['leave_request_days','leave_cancellation_requests'] LOOP
  EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY',tab);EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY',tab);
  EXECUTE format('CREATE POLICY leave_child_read ON %I FOR SELECT USING(EXISTS(SELECT 1 FROM leave_requests r WHERE r.tenant_id=%I.tenant_id AND r.id=request_id))',tab,tab);
  EXECUTE format('CREATE POLICY leave_child_insert ON %I FOR INSERT WITH CHECK(EXISTS(SELECT 1 FROM leave_requests r WHERE r.tenant_id=%I.tenant_id AND r.id=request_id AND own_employee(r.tenant_id,r.employee_id) AND has_permission(r.tenant_id,''ess.leave.apply'')))',tab,tab);
  EXECUTE format('GRANT SELECT,INSERT ON %I TO hrerp_app',tab);
 END LOOP;
END $$;
CREATE POLICY leave_cancel_update ON leave_cancellation_requests FOR UPDATE USING(has_permission(tenant_id,'workflow.act')) WITH CHECK(authenticated_tenant(tenant_id));
GRANT UPDATE ON leave_cancellation_requests TO hrerp_app;
CREATE POLICY leave_workflow_cancel ON workflow_instances FOR UPDATE USING(authenticated_tenant(tenant_id) AND requester_id IN(SELECT id FROM tenant_memberships WHERE tenant_id=workflow_instances.tenant_id) AND has_permission(tenant_id,'ess.leave.apply')) WITH CHECK(status='CANCELLED');
CREATE POLICY leave_notification_insert ON notifications FOR INSERT WITH CHECK(authenticated_tenant(tenant_id) AND has_permission(tenant_id,'ess.leave.apply'));
CREATE POLICY leave_schedule_read ON employee_shift_occurrences FOR SELECT USING(authenticated_tenant(tenant_id) AND ((has_permission(tenant_id,'leave.view') AND time_scope(tenant_id,branch_id,legal_entity_id)) OR (has_permission(tenant_id,'ess.leave.view') AND own_employee(tenant_id,employee_id))));
