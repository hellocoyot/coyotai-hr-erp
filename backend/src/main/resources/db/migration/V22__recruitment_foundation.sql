INSERT INTO permissions(code,module) SELECT p,'recruitment' FROM unnest(ARRAY[
 'recruitment.configuration.view','recruitment.configuration.manage','recruitment.requisition.view','recruitment.requisition.create',
 'recruitment.requisition.manage','recruitment.requisition.approve','recruitment.job.view','recruitment.job.manage',
 'recruitment.candidate.view','recruitment.candidate.manage','recruitment.pipeline.manage','recruitment.interview.schedule',
 'recruitment.interview.evaluate','recruitment.selection.manage','recruitment.selection.approve','recruitment.offer.create',
 'recruitment.offer.approve','recruitment.offer.release','recruitment.convert','recruitment.compensation.view','recruitment.compensation.manage','recruitment.report.view'
]) p;
CREATE TABLE recruitment_definitions(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL REFERENCES tenants(id),kind varchar(20) NOT NULL CHECK(kind IN('SOURCE','HIRING_REASON','PIPELINE','ROUND','SCORECARD')),
 code varchar(40) NOT NULL,name varchar(200) NOT NULL,latest_version integer NOT NULL CHECK(latest_version>0),status varchar(10) NOT NULL DEFAULT 'ACTIVE' CHECK(status IN('ACTIVE','INACTIVE')),
 UNIQUE(tenant_id,id),UNIQUE(tenant_id,kind,code)
);
CREATE TABLE recruitment_definition_versions(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,definition_id uuid NOT NULL,version integer NOT NULL,effective_from date NOT NULL,
 name varchar(200) NOT NULL,configuration jsonb NOT NULL,created_by uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(tenant_id,id),UNIQUE(tenant_id,definition_id,version),FOREIGN KEY(tenant_id,definition_id) REFERENCES recruitment_definitions(tenant_id,id),
 FOREIGN KEY(tenant_id,created_by) REFERENCES tenant_memberships(tenant_id,user_id)
);
CREATE TABLE manpower_requisitions(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,request_key uuid NOT NULL,creation_fingerprint varchar(64) NOT NULL,code varchar(40) NOT NULL,title varchar(200) NOT NULL,
 legal_entity_id uuid NOT NULL,branch_id uuid NOT NULL,department_id uuid NOT NULL,designation_id uuid NOT NULL,job_grade_id uuid,employment_type_id uuid NOT NULL,
 positions integer NOT NULL CHECK(positions BETWEEN 1 AND 1000),allocated_positions integer NOT NULL DEFAULT 0 CHECK(allocated_positions>=0 AND allocated_positions<=positions),hiring_reason_version_id uuid NOT NULL,replacement_employee_id uuid,
 expected_joining_date date NOT NULL,description varchar(10000) NOT NULL,qualifications varchar(2000) NOT NULL,experience_months integer NOT NULL CHECK(experience_months BETWEEN 0 AND 1200),remarks varchar(2000) NOT NULL,
 route_version_id uuid NOT NULL,has_budget boolean NOT NULL DEFAULT false,status varchar(20) NOT NULL CHECK(status IN('DRAFT','PENDING_APPROVAL','APPROVED','REJECTED','CANCELLED','CLOSED')),
 version bigint NOT NULL DEFAULT 0,created_by uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),UNIQUE(tenant_id,id),UNIQUE(tenant_id,code),UNIQUE(tenant_id,request_key),
 FOREIGN KEY(tenant_id,legal_entity_id) REFERENCES legal_entities(tenant_id,id),FOREIGN KEY(tenant_id,branch_id) REFERENCES branches(tenant_id,id),
 FOREIGN KEY(tenant_id,department_id) REFERENCES departments(tenant_id,id),FOREIGN KEY(tenant_id,designation_id) REFERENCES designations(tenant_id,id),
 FOREIGN KEY(tenant_id,job_grade_id) REFERENCES job_grades(tenant_id,id),FOREIGN KEY(tenant_id,employment_type_id) REFERENCES employment_types(tenant_id,id),
 FOREIGN KEY(tenant_id,hiring_reason_version_id) REFERENCES recruitment_definition_versions(tenant_id,id),FOREIGN KEY(tenant_id,replacement_employee_id) REFERENCES employees(tenant_id,id),
 FOREIGN KEY(tenant_id,route_version_id) REFERENCES workflow_route_versions(tenant_id,id),FOREIGN KEY(tenant_id,created_by) REFERENCES tenant_memberships(tenant_id,user_id)
);
CREATE TABLE requisition_budgets(
 tenant_id uuid NOT NULL,requisition_id uuid NOT NULL,minimum_amount numeric(18,2) NOT NULL CHECK(minimum_amount>=0),maximum_amount numeric(18,2) NOT NULL,
 currency varchar(3) NOT NULL,CHECK(maximum_amount>=minimum_amount),PRIMARY KEY(tenant_id,requisition_id),FOREIGN KEY(tenant_id,requisition_id) REFERENCES manpower_requisitions(tenant_id,id)
);
CREATE TABLE job_openings(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,request_key uuid NOT NULL,creation_fingerprint varchar(64) NOT NULL,code varchar(40) NOT NULL,title varchar(200) NOT NULL,requisition_id uuid NOT NULL,
 legal_entity_id uuid NOT NULL,branch_id uuid NOT NULL,department_id uuid NOT NULL,designation_id uuid NOT NULL,employment_type_id uuid NOT NULL,job_grade_id uuid,work_location_id uuid NOT NULL,
 positions integer NOT NULL CHECK(positions BETWEEN 1 AND 1000),filled_positions integer NOT NULL DEFAULT 0 CHECK(filled_positions>=0 AND filled_positions<=positions),
 opening_date date NOT NULL,closing_date date NOT NULL CHECK(closing_date>=opening_date),pipeline_version_id uuid NOT NULL,
 recruiter_id uuid NOT NULL,hiring_manager_id uuid NOT NULL,description varchar(10000) NOT NULL,skills varchar(2000) NOT NULL,
 status varchar(15) NOT NULL CHECK(status IN('DRAFT','OPEN','ON_HOLD','CLOSED','CANCELLED')),version bigint NOT NULL DEFAULT 0,
 created_by uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),UNIQUE(tenant_id,id),UNIQUE(tenant_id,code),UNIQUE(tenant_id,request_key),
 FOREIGN KEY(tenant_id,requisition_id) REFERENCES manpower_requisitions(tenant_id,id),FOREIGN KEY(tenant_id,legal_entity_id) REFERENCES legal_entities(tenant_id,id),
 FOREIGN KEY(tenant_id,branch_id) REFERENCES branches(tenant_id,id),FOREIGN KEY(tenant_id,department_id) REFERENCES departments(tenant_id,id),
 FOREIGN KEY(tenant_id,designation_id) REFERENCES designations(tenant_id,id),FOREIGN KEY(tenant_id,employment_type_id) REFERENCES employment_types(tenant_id,id),
 FOREIGN KEY(tenant_id,job_grade_id) REFERENCES job_grades(tenant_id,id),FOREIGN KEY(tenant_id,work_location_id,branch_id) REFERENCES work_locations(tenant_id,id,branch_id),
 FOREIGN KEY(tenant_id,pipeline_version_id) REFERENCES recruitment_definition_versions(tenant_id,id),FOREIGN KEY(tenant_id,recruiter_id) REFERENCES tenant_memberships(tenant_id,id),
 FOREIGN KEY(tenant_id,hiring_manager_id) REFERENCES tenant_memberships(tenant_id,id),FOREIGN KEY(tenant_id,created_by) REFERENCES tenant_memberships(tenant_id,user_id)
);
CREATE TABLE requisition_budget_events(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,requisition_id uuid NOT NULL,previous_budget jsonb,next_budget jsonb NOT NULL,
 actor_id uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),
 FOREIGN KEY(tenant_id,requisition_id) REFERENCES manpower_requisitions(tenant_id,id),FOREIGN KEY(tenant_id,actor_id) REFERENCES tenant_memberships(tenant_id,user_id)
);
CREATE INDEX recruitment_job_scope_idx ON job_openings(tenant_id,branch_id,status,closing_date);
CREATE TABLE recruitment_events(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,resource_kind varchar(20) NOT NULL CHECK(resource_kind IN('REQUISITION','JOB','CONFIGURATION')),
 resource_id uuid NOT NULL,legal_entity_id uuid,branch_id uuid,action varchar(50) NOT NULL,reason varchar(2000) NOT NULL,
 previous_value jsonb,next_value jsonb NOT NULL,actor_id uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),
 FOREIGN KEY(tenant_id,legal_entity_id) REFERENCES legal_entities(tenant_id,id),FOREIGN KEY(tenant_id,branch_id) REFERENCES branches(tenant_id,id),FOREIGN KEY(tenant_id,actor_id) REFERENCES tenant_memberships(tenant_id,user_id)
);

DO $$ DECLARE tab text; BEGIN
 FOREACH tab IN ARRAY ARRAY['recruitment_definitions','recruitment_definition_versions'] LOOP
  EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY',tab);EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY',tab);
  EXECUTE format('CREATE POLICY recruitment_config_read ON %I FOR SELECT USING(authenticated_tenant(tenant_id) AND (has_permission(tenant_id,''recruitment.configuration.view'') OR has_permission(tenant_id,''recruitment.requisition.view'') OR has_permission(tenant_id,''recruitment.job.view'') OR has_permission(tenant_id,''recruitment.candidate.view'') OR has_permission(tenant_id,''recruitment.interview.evaluate'')))',tab);
  EXECUTE format('CREATE POLICY recruitment_config_insert ON %I FOR INSERT WITH CHECK(time_scope(tenant_id,NULL,NULL) AND (has_permission(tenant_id,''recruitment.configuration.manage'') OR has_permission(tenant_id,''recruitment.pipeline.manage'')))',tab);
  EXECUTE format('GRANT SELECT,INSERT ON %I TO hrerp_app',tab);
 END LOOP;
END $$;
CREATE POLICY recruitment_definition_update ON recruitment_definitions FOR UPDATE USING(time_scope(tenant_id,NULL,NULL) AND (has_permission(tenant_id,'recruitment.configuration.manage') OR has_permission(tenant_id,'recruitment.pipeline.manage'))) WITH CHECK(authenticated_tenant(tenant_id));
GRANT UPDATE(name,latest_version,status) ON recruitment_definitions TO hrerp_app;
ALTER TABLE manpower_requisitions ENABLE ROW LEVEL SECURITY;ALTER TABLE manpower_requisitions FORCE ROW LEVEL SECURITY;
CREATE POLICY requisition_read ON manpower_requisitions FOR SELECT USING(time_scope(tenant_id,branch_id,legal_entity_id) AND has_permission(tenant_id,'recruitment.requisition.view'));
CREATE POLICY requisition_insert ON manpower_requisitions FOR INSERT WITH CHECK(time_scope(tenant_id,branch_id,legal_entity_id) AND has_permission(tenant_id,'recruitment.requisition.create') AND status='DRAFT');
CREATE POLICY requisition_update ON manpower_requisitions FOR UPDATE USING(time_scope(tenant_id,branch_id,legal_entity_id) AND (has_permission(tenant_id,'recruitment.requisition.manage') OR has_permission(tenant_id,'recruitment.requisition.approve'))) WITH CHECK(authenticated_tenant(tenant_id));
CREATE POLICY requisition_capacity_update ON manpower_requisitions FOR UPDATE USING(time_scope(tenant_id,branch_id,legal_entity_id) AND has_permission(tenant_id,'recruitment.job.manage')) WITH CHECK(authenticated_tenant(tenant_id));
GRANT SELECT,INSERT,UPDATE ON manpower_requisitions TO hrerp_app;
ALTER TABLE requisition_budgets ENABLE ROW LEVEL SECURITY;ALTER TABLE requisition_budgets FORCE ROW LEVEL SECURITY;
CREATE POLICY budget_read ON requisition_budgets FOR SELECT USING(has_permission(tenant_id,'recruitment.compensation.view') AND EXISTS(SELECT 1 FROM manpower_requisitions r WHERE r.tenant_id=requisition_budgets.tenant_id AND r.id=requisition_id));
CREATE POLICY budget_insert ON requisition_budgets FOR INSERT WITH CHECK(has_permission(tenant_id,'recruitment.compensation.manage') AND EXISTS(SELECT 1 FROM manpower_requisitions r WHERE r.tenant_id=requisition_budgets.tenant_id AND r.id=requisition_id AND r.status='DRAFT'));
CREATE POLICY budget_update ON requisition_budgets FOR UPDATE USING(has_permission(tenant_id,'recruitment.compensation.manage') AND EXISTS(SELECT 1 FROM manpower_requisitions r WHERE r.tenant_id=requisition_budgets.tenant_id AND r.id=requisition_id AND r.status='DRAFT')) WITH CHECK(authenticated_tenant(tenant_id));
GRANT SELECT,INSERT,UPDATE ON requisition_budgets TO hrerp_app;
ALTER TABLE requisition_budget_events ENABLE ROW LEVEL SECURITY;ALTER TABLE requisition_budget_events FORCE ROW LEVEL SECURITY;
CREATE POLICY budget_event_read ON requisition_budget_events FOR SELECT USING(has_permission(tenant_id,'recruitment.compensation.view') AND EXISTS(SELECT 1 FROM manpower_requisitions r WHERE r.tenant_id=requisition_budget_events.tenant_id AND r.id=requisition_id));
CREATE POLICY budget_event_insert ON requisition_budget_events FOR INSERT WITH CHECK(has_permission(tenant_id,'recruitment.compensation.manage') AND EXISTS(SELECT 1 FROM manpower_requisitions r WHERE r.tenant_id=requisition_budget_events.tenant_id AND r.id=requisition_id AND r.status='DRAFT'));
GRANT SELECT,INSERT ON requisition_budget_events TO hrerp_app;
ALTER TABLE job_openings ENABLE ROW LEVEL SECURITY;ALTER TABLE job_openings FORCE ROW LEVEL SECURITY;
CREATE POLICY job_read ON job_openings FOR SELECT USING(time_scope(tenant_id,branch_id,legal_entity_id) AND (has_permission(tenant_id,'recruitment.job.view') OR has_permission(tenant_id,'recruitment.job.manage') OR has_permission(tenant_id,'recruitment.candidate.view')));
CREATE POLICY job_insert ON job_openings FOR INSERT WITH CHECK(time_scope(tenant_id,branch_id,legal_entity_id) AND has_permission(tenant_id,'recruitment.job.manage') AND filled_positions=0);
CREATE POLICY job_update ON job_openings FOR UPDATE USING(time_scope(tenant_id,branch_id,legal_entity_id) AND (has_permission(tenant_id,'recruitment.job.manage') OR has_permission(tenant_id,'recruitment.convert'))) WITH CHECK(authenticated_tenant(tenant_id));
GRANT SELECT,INSERT,UPDATE ON job_openings TO hrerp_app;
ALTER TABLE recruitment_events ENABLE ROW LEVEL SECURITY;ALTER TABLE recruitment_events FORCE ROW LEVEL SECURITY;
CREATE POLICY recruitment_event_read ON recruitment_events FOR SELECT USING(time_scope(tenant_id,branch_id,legal_entity_id) AND ((resource_kind='REQUISITION' AND has_permission(tenant_id,'recruitment.requisition.view')) OR (resource_kind='JOB' AND has_permission(tenant_id,'recruitment.job.view')) OR (resource_kind='CONFIGURATION' AND has_permission(tenant_id,'recruitment.configuration.view'))));
CREATE POLICY recruitment_event_insert ON recruitment_events FOR INSERT WITH CHECK(authenticated_tenant(tenant_id) AND time_scope(tenant_id,branch_id,legal_entity_id));
GRANT SELECT,INSERT ON recruitment_events TO hrerp_app;

ALTER TABLE workflow_routes DROP CONSTRAINT workflow_routes_domain_check;
ALTER TABLE workflow_routes ADD CHECK(domain IN('REGULARIZATION','LEAVE','LEAVE_CANCELLATION','OVERTIME','COMP_OFF','PAYROLL_SALARY','PAYROLL_RUN','PAYROLL_INPUT','PAYROLL_ADVANCE','PAYROLL_SETTLEMENT','RECRUITMENT_REQUISITION','RECRUITMENT_SELECTION','RECRUITMENT_OFFER'));
ALTER TABLE workflow_instances DROP CONSTRAINT workflow_instances_check;
ALTER TABLE workflow_instances ADD CONSTRAINT workflow_subject_check CHECK((employee_id IS NOT NULL AND branch_id IS NOT NULL) OR (employee_id IS NULL AND branch_id IS NULL AND domain='PAYROLL_RUN') OR (employee_id IS NULL AND branch_id IS NOT NULL AND domain IN('RECRUITMENT_REQUISITION','RECRUITMENT_SELECTION','RECRUITMENT_OFFER')));
CREATE POLICY recruitment_notification_insert ON notifications FOR INSERT WITH CHECK(authenticated_tenant(tenant_id) AND (has_permission(tenant_id,'recruitment.requisition.manage') OR has_permission(tenant_id,'recruitment.candidate.manage') OR has_permission(tenant_id,'recruitment.interview.schedule') OR has_permission(tenant_id,'recruitment.offer.release')));
CREATE OR REPLACE FUNCTION authorized_membership_directory(selected_tenant uuid)
RETURNS TABLE(membership_id uuid,display_name varchar,status varchar)
LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path=pg_catalog,public AS $$
BEGIN
 IF selected_tenant IS DISTINCT FROM nullif(current_setting('app.tenant_id',true),'')::uuid OR NOT EXISTS(
  SELECT 1 FROM public.tenant_memberships m JOIN public.user_accounts u ON u.id=m.user_id JOIN public.tenants t ON t.id=m.tenant_id
  JOIN public.user_role_assignments a ON a.tenant_id=m.tenant_id AND a.membership_id=m.id
  JOIN public.roles r ON r.tenant_id=a.tenant_id AND r.id=a.role_id JOIN public.role_permissions p ON p.tenant_id=r.tenant_id AND p.role_id=r.id
  WHERE m.tenant_id=selected_tenant AND m.status='ACTIVE' AND u.status='ACTIVE' AND r.status='ACTIVE' AND t.status IN ('ACTIVE','TRIAL')
  AND u.issuer=current_setting('app.issuer',true) AND u.subject=current_setting('app.subject',true)
  AND p.permission_code IN ('employee.account.manage','onboarding.create','onboarding.template.manage','workflow.manage','recruitment.job.manage','recruitment.interview.schedule')
 ) THEN RAISE insufficient_privilege USING MESSAGE='Membership directory access denied'; END IF;
 RETURN QUERY SELECT m.id,u.display_name,m.status FROM public.tenant_memberships m JOIN public.user_accounts u ON u.id=m.user_id
 WHERE m.tenant_id=selected_tenant AND m.status='ACTIVE' AND u.status='ACTIVE' ORDER BY u.display_name,m.id;
END $$;
