-- Payroll access is opt-in. No existing role or named account receives these rights.
INSERT INTO permissions(code,module) SELECT x,'payroll' FROM unnest(ARRAY[
 'payroll.configuration.view','payroll.configuration.manage','payroll.component.manage','payroll.structure.manage',
 'payroll.statutory.manage','payroll.salary.view','payroll.salary.assign','payroll.salary.revise','payroll.salary.approve',
 'payroll.run.create','payroll.run.validate','payroll.run.calculate','payroll.run.review','payroll.run.approve',
 'payroll.run.finalize','payroll.run.reopen','payroll.input.manage','payroll.input.approve',
 'payroll.payment.view','payroll.payment.export','payroll.payment.reconcile','payroll.payslip.generate',
 'payroll.payslip.view','payroll.payslip.download','payroll.report.view','payroll.report.export',
 'payroll.advance.create','payroll.advance.approve','payroll.advance.manage',
 'payroll.settlement.calculate','payroll.settlement.approve','payroll.settlement.finalize',
 'ess.payroll.salary.view','ess.payroll.payslip.view','ess.payroll.advance.apply'
]) x;

CREATE TABLE payroll_definitions(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL REFERENCES tenants(id),kind varchar(20) NOT NULL CHECK(kind IN('GROUP','COMPONENT','STRUCTURE','STATUTORY')),
 code varchar(40) NOT NULL CHECK(code ~ '^[A-Z][A-Z0-9_]{1,39}$'),name varchar(200) NOT NULL,
 legal_entity_id uuid,latest_version integer NOT NULL CHECK(latest_version>0),status varchar(10) NOT NULL DEFAULT 'ACTIVE' CHECK(status IN('ACTIVE','INACTIVE')),
 UNIQUE(tenant_id,id),UNIQUE(tenant_id,kind,code),FOREIGN KEY(tenant_id,legal_entity_id) REFERENCES legal_entities(tenant_id,id)
);
CREATE TABLE payroll_definition_versions(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,definition_id uuid NOT NULL,version integer NOT NULL CHECK(version>0),effective_from date NOT NULL,
 name varchar(200) NOT NULL,configuration jsonb NOT NULL CHECK(jsonb_typeof(configuration)='object'),created_by uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(tenant_id,id),UNIQUE(tenant_id,definition_id,version),FOREIGN KEY(tenant_id,definition_id) REFERENCES payroll_definitions(tenant_id,id),
 FOREIGN KEY(tenant_id,created_by) REFERENCES tenant_memberships(tenant_id,user_id)
);
CREATE TABLE payroll_periods(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,group_version_id uuid NOT NULL,group_id uuid NOT NULL,legal_entity_id uuid NOT NULL,
 name varchar(200) NOT NULL,from_date date NOT NULL,to_date date NOT NULL,cutoff_date date NOT NULL,processing_date date NOT NULL,payment_date date NOT NULL,
 CHECK(to_date>=from_date AND cutoff_date>=to_date AND processing_date>=cutoff_date AND payment_date>=processing_date),
 UNIQUE(tenant_id,id),UNIQUE(tenant_id,group_id,from_date),
 FOREIGN KEY(tenant_id,group_version_id) REFERENCES payroll_definition_versions(tenant_id,id),
 FOREIGN KEY(tenant_id,group_id) REFERENCES payroll_definitions(tenant_id,id),FOREIGN KEY(tenant_id,legal_entity_id) REFERENCES legal_entities(tenant_id,id)
);
CREATE TABLE employee_salary_assignments(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,employee_id uuid NOT NULL,group_id uuid NOT NULL,group_version_id uuid NOT NULL,structure_version_id uuid NOT NULL,
 legal_entity_id uuid NOT NULL,branch_id uuid NOT NULL,from_date date NOT NULL,to_date date NOT NULL,
 component_values jsonb NOT NULL,own_summary jsonb NOT NULL,reason varchar(1000) NOT NULL,request_key uuid NOT NULL,
 status varchar(20) NOT NULL CHECK(status IN('PENDING','APPROVED','REJECTED')),created_by uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),
 CHECK(to_date>=from_date),UNIQUE(tenant_id,id),UNIQUE(tenant_id,request_key),
 FOREIGN KEY(tenant_id,employee_id) REFERENCES employees(tenant_id,id),FOREIGN KEY(tenant_id,group_id) REFERENCES payroll_definitions(tenant_id,id),
 FOREIGN KEY(tenant_id,group_version_id) REFERENCES payroll_definition_versions(tenant_id,id),FOREIGN KEY(tenant_id,structure_version_id) REFERENCES payroll_definition_versions(tenant_id,id),
 FOREIGN KEY(tenant_id,legal_entity_id) REFERENCES legal_entities(tenant_id,id),FOREIGN KEY(tenant_id,branch_id) REFERENCES branches(tenant_id,id),
 FOREIGN KEY(tenant_id,created_by) REFERENCES tenant_memberships(tenant_id,user_id)
);
CREATE INDEX salary_dates_idx ON employee_salary_assignments(tenant_id,employee_id,from_date,to_date);

DO $$ DECLARE tab text; BEGIN
 FOREACH tab IN ARRAY ARRAY['payroll_definitions','payroll_definition_versions'] LOOP
  EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY',tab); EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY',tab);
  EXECUTE format('CREATE POLICY payroll_config_read ON %I FOR SELECT USING(authenticated_tenant(tenant_id) AND (has_permission(tenant_id,''payroll.configuration.view'') OR has_permission(tenant_id,''payroll.salary.view'') OR has_permission(tenant_id,''payroll.run.calculate'')))',tab);
  EXECUTE format('CREATE POLICY payroll_config_insert ON %I FOR INSERT WITH CHECK(authenticated_tenant(tenant_id) AND time_scope(tenant_id,NULL,NULL) AND (has_permission(tenant_id,''payroll.configuration.manage'') OR has_permission(tenant_id,''payroll.component.manage'') OR has_permission(tenant_id,''payroll.structure.manage'') OR has_permission(tenant_id,''payroll.statutory.manage'')))',tab);
  EXECUTE format('GRANT SELECT,INSERT ON %I TO hrerp_app',tab);
 END LOOP;
END $$;
CREATE POLICY payroll_definition_scope ON payroll_definitions AS RESTRICTIVE FOR SELECT USING(legal_entity_id IS NULL OR time_scope(tenant_id,NULL,legal_entity_id));
CREATE POLICY payroll_version_scope ON payroll_definition_versions AS RESTRICTIVE FOR SELECT USING(EXISTS(SELECT 1 FROM payroll_definitions d WHERE d.tenant_id=payroll_definition_versions.tenant_id AND d.id=definition_id));
CREATE POLICY payroll_config_update ON payroll_definitions FOR UPDATE USING(authenticated_tenant(tenant_id) AND time_scope(tenant_id,NULL,NULL) AND (has_permission(tenant_id,'payroll.configuration.manage') OR has_permission(tenant_id,'payroll.component.manage') OR has_permission(tenant_id,'payroll.structure.manage') OR has_permission(tenant_id,'payroll.statutory.manage'))) WITH CHECK(authenticated_tenant(tenant_id));
GRANT UPDATE(name,latest_version,status) ON payroll_definitions TO hrerp_app;
ALTER TABLE payroll_periods ENABLE ROW LEVEL SECURITY; ALTER TABLE payroll_periods FORCE ROW LEVEL SECURITY;
CREATE POLICY payroll_period_read ON payroll_periods FOR SELECT USING(time_scope(tenant_id,NULL,legal_entity_id) AND (has_permission(tenant_id,'payroll.configuration.view') OR has_permission(tenant_id,'payroll.run.review') OR has_permission(tenant_id,'payroll.run.calculate')));
CREATE POLICY payroll_period_insert ON payroll_periods FOR INSERT WITH CHECK(time_scope(tenant_id,NULL,legal_entity_id) AND has_permission(tenant_id,'payroll.configuration.manage'));
GRANT SELECT,INSERT ON payroll_periods TO hrerp_app;
ALTER TABLE employee_salary_assignments ENABLE ROW LEVEL SECURITY; ALTER TABLE employee_salary_assignments FORCE ROW LEVEL SECURITY;
CREATE POLICY salary_read ON employee_salary_assignments FOR SELECT USING(authenticated_tenant(tenant_id) AND ((time_scope(tenant_id,branch_id,legal_entity_id) AND (has_permission(tenant_id,'payroll.salary.view') OR has_permission(tenant_id,'payroll.run.calculate'))) OR (has_permission(tenant_id,'ess.payroll.salary.view') AND own_employee(tenant_id,employee_id) AND status='APPROVED')));
CREATE POLICY salary_insert ON employee_salary_assignments FOR INSERT WITH CHECK(time_scope(tenant_id,branch_id,legal_entity_id) AND has_permission(tenant_id,'payroll.salary.assign') AND status='PENDING');
CREATE POLICY salary_update ON employee_salary_assignments FOR UPDATE USING(time_scope(tenant_id,branch_id,legal_entity_id) AND has_permission(tenant_id,'payroll.salary.approve')) WITH CHECK(authenticated_tenant(tenant_id));
GRANT SELECT,INSERT,UPDATE(status) ON employee_salary_assignments TO hrerp_app;
CREATE FUNCTION guard_salary_decision() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF OLD.status<>'PENDING' OR NEW.status NOT IN('APPROVED','REJECTED') THEN RAISE EXCEPTION 'Salary decisions cannot be overwritten'; END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER salary_decision_guard BEFORE UPDATE ON employee_salary_assignments FOR EACH ROW EXECUTE FUNCTION guard_salary_decision();

CREATE TABLE payroll_configuration_actions(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,definition_id uuid NOT NULL,old_status varchar(10) NOT NULL,new_status varchar(10) NOT NULL,
 reason varchar(1000) NOT NULL,actor_id uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),
 FOREIGN KEY(tenant_id,definition_id) REFERENCES payroll_definitions(tenant_id,id),FOREIGN KEY(tenant_id,actor_id) REFERENCES tenant_memberships(tenant_id,user_id)
);
ALTER TABLE payroll_configuration_actions ENABLE ROW LEVEL SECURITY;ALTER TABLE payroll_configuration_actions FORCE ROW LEVEL SECURITY;
CREATE POLICY payroll_action_read ON payroll_configuration_actions FOR SELECT USING(EXISTS(SELECT 1 FROM payroll_definitions d WHERE d.tenant_id=payroll_configuration_actions.tenant_id AND d.id=definition_id));
CREATE POLICY payroll_action_insert ON payroll_configuration_actions FOR INSERT WITH CHECK(authenticated_tenant(tenant_id) AND time_scope(tenant_id,NULL,NULL));
GRANT SELECT,INSERT ON payroll_configuration_actions TO hrerp_app;

-- Extend the shared approval engine, never introduce a payroll-only approval store.
ALTER TABLE workflow_routes DROP CONSTRAINT workflow_routes_domain_check;
ALTER TABLE workflow_routes ADD CHECK(domain IN('REGULARIZATION','LEAVE','LEAVE_CANCELLATION','OVERTIME','COMP_OFF','PAYROLL_SALARY','PAYROLL_RUN','PAYROLL_INPUT','PAYROLL_ADVANCE','PAYROLL_SETTLEMENT'));
ALTER TABLE workflow_instances ALTER COLUMN employee_id DROP NOT NULL;
ALTER TABLE workflow_instances ALTER COLUMN branch_id DROP NOT NULL;
ALTER TABLE workflow_instances ADD CHECK((employee_id IS NOT NULL AND branch_id IS NOT NULL) OR (employee_id IS NULL AND branch_id IS NULL AND domain='PAYROLL_RUN'));
CREATE POLICY payroll_notification_insert ON notifications FOR INSERT WITH CHECK(authenticated_tenant(tenant_id) AND (has_permission(tenant_id,'payroll.salary.assign') OR has_permission(tenant_id,'payroll.run.create') OR has_permission(tenant_id,'payroll.payslip.generate') OR has_permission(tenant_id,'payroll.advance.create')));

