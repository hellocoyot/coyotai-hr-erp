CREATE TABLE onboarding_templates(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL REFERENCES tenants(id),code varchar(40) NOT NULL,
 name varchar(200) NOT NULL,status varchar(10) NOT NULL DEFAULT 'ACTIVE' CHECK(status IN ('ACTIVE','INACTIVE')),
 latest_version integer NOT NULL DEFAULT 0,created_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(tenant_id,id),UNIQUE(tenant_id,code)
);
CREATE TABLE onboarding_template_versions(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,template_id uuid NOT NULL,version_number integer NOT NULL,
 name varchar(200) NOT NULL,description varchar(1000),legal_entity_id uuid,branch_id uuid,department_id uuid,
 employee_category_id uuid,employment_type_id uuid,created_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(tenant_id,id),UNIQUE(tenant_id,template_id,version_number),
 FOREIGN KEY(tenant_id,template_id) REFERENCES onboarding_templates(tenant_id,id),
 FOREIGN KEY(tenant_id,legal_entity_id) REFERENCES legal_entities(tenant_id,id),
 FOREIGN KEY(tenant_id,branch_id) REFERENCES branches(tenant_id,id),
 FOREIGN KEY(tenant_id,department_id) REFERENCES departments(tenant_id,id),
 FOREIGN KEY(tenant_id,employee_category_id) REFERENCES employee_categories(tenant_id,id),
 FOREIGN KEY(tenant_id,employment_type_id) REFERENCES employment_types(tenant_id,id)
);
CREATE TABLE onboarding_template_tasks(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,version_id uuid NOT NULL,
 title varchar(200) NOT NULL,description varchar(1000),category varchar(50) NOT NULL,
 owner_type varchar(30) NOT NULL CHECK(owner_type IN ('EMPLOYEE','HR','REPORTING_MANAGER','SPECIFIC_USER')),
 specific_membership_id uuid,mandatory boolean NOT NULL,verification_required boolean NOT NULL,
 acknowledgement_required boolean NOT NULL,due_anchor varchar(20) NOT NULL CHECK(due_anchor IN ('START_DATE','JOINING_DATE')),
 due_offset_days integer NOT NULL CHECK(due_offset_days BETWEEN -365 AND 365),display_order integer NOT NULL,
 CHECK((owner_type='SPECIFIC_USER')=(specific_membership_id IS NOT NULL)),
 UNIQUE(tenant_id,id),UNIQUE(tenant_id,version_id,display_order),
 FOREIGN KEY(tenant_id,version_id) REFERENCES onboarding_template_versions(tenant_id,id),
 FOREIGN KEY(tenant_id,specific_membership_id) REFERENCES tenant_memberships(tenant_id,id)
);
CREATE TABLE onboarding_instances(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,request_key uuid NOT NULL,employee_id uuid NOT NULL,template_version_id uuid NOT NULL,
 assigned_hr_id uuid NOT NULL,start_date date NOT NULL,expected_completion_date date NOT NULL,
 status varchar(20) NOT NULL DEFAULT 'IN_PROGRESS' CHECK(status IN ('IN_PROGRESS','COMPLETED','CANCELLED')),
 version bigint NOT NULL DEFAULT 0,created_at timestamptz NOT NULL DEFAULT now(),completed_at timestamptz,
 CHECK(expected_completion_date>=start_date),
 UNIQUE(tenant_id,id),UNIQUE(tenant_id,id,employee_id),UNIQUE(tenant_id,request_key),
 FOREIGN KEY(tenant_id,employee_id) REFERENCES employees(tenant_id,id),
 FOREIGN KEY(tenant_id,template_version_id) REFERENCES onboarding_template_versions(tenant_id,id),
 FOREIGN KEY(tenant_id,assigned_hr_id) REFERENCES tenant_memberships(tenant_id,id)
);
CREATE UNIQUE INDEX one_active_onboarding_idx ON onboarding_instances(tenant_id,employee_id) WHERE status='IN_PROGRESS';
CREATE INDEX onboarding_employee_idx ON onboarding_instances(tenant_id,employee_id,status);
CREATE TABLE onboarding_tasks(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,instance_id uuid NOT NULL,employee_id uuid NOT NULL,definition_id uuid NOT NULL,
 title varchar(200) NOT NULL,description varchar(1000),category varchar(50) NOT NULL,owner_type varchar(30) NOT NULL,
 owner_membership_id uuid NOT NULL,mandatory boolean NOT NULL,verification_required boolean NOT NULL,
 acknowledgement_required boolean NOT NULL,acknowledged_at timestamptz,submitted_by uuid,
 due_date date NOT NULL,display_order integer NOT NULL,
 status varchar(30) NOT NULL DEFAULT 'NOT_STARTED' CHECK(status IN ('NOT_STARTED','IN_PROGRESS','PENDING_VERIFICATION','COMPLETED','REJECTED','SKIPPED','CANCELLED')),
 version bigint NOT NULL DEFAULT 0,updated_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(tenant_id,id),UNIQUE(tenant_id,id,instance_id),
 FOREIGN KEY(tenant_id,instance_id,employee_id) REFERENCES onboarding_instances(tenant_id,id,employee_id),
 FOREIGN KEY(tenant_id,definition_id) REFERENCES onboarding_template_tasks(tenant_id,id),
 FOREIGN KEY(tenant_id,owner_membership_id) REFERENCES tenant_memberships(tenant_id,id),
 FOREIGN KEY(tenant_id,submitted_by) REFERENCES tenant_memberships(tenant_id,id)
);
CREATE INDEX onboarding_owner_idx ON onboarding_tasks(tenant_id,owner_membership_id,status);
CREATE TABLE onboarding_actions(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,instance_id uuid NOT NULL,task_id uuid,
 actor_membership_id uuid NOT NULL,action varchar(40) NOT NULL,from_status varchar(30),to_status varchar(30) NOT NULL,
 comments varchar(1000),created_at timestamptz NOT NULL DEFAULT now(),
 FOREIGN KEY(tenant_id,instance_id) REFERENCES onboarding_instances(tenant_id,id),
 FOREIGN KEY(tenant_id,task_id,instance_id) REFERENCES onboarding_tasks(tenant_id,id,instance_id),
 FOREIGN KEY(tenant_id,actor_membership_id) REFERENCES tenant_memberships(tenant_id,id)
);

ALTER TABLE onboarding_templates ENABLE ROW LEVEL SECURITY;
ALTER TABLE onboarding_templates FORCE ROW LEVEL SECURITY;
CREATE POLICY onboarding_templates_read ON onboarding_templates FOR SELECT USING(authenticated_tenant(tenant_id) AND (
 has_permission(tenant_id,'onboarding.view') OR has_permission(tenant_id,'onboarding.template.manage') OR has_permission(tenant_id,'onboarding.create')));
CREATE POLICY onboarding_templates_insert ON onboarding_templates FOR INSERT WITH CHECK(has_permission(tenant_id,'onboarding.template.manage'));
GRANT SELECT,INSERT ON onboarding_templates TO hrerp_app;

ALTER TABLE onboarding_template_versions ENABLE ROW LEVEL SECURITY;
ALTER TABLE onboarding_template_versions FORCE ROW LEVEL SECURITY;
CREATE POLICY onboarding_template_versions_read ON onboarding_template_versions FOR SELECT USING(authenticated_tenant(tenant_id) AND (
 has_permission(tenant_id,'onboarding.view') OR has_permission(tenant_id,'onboarding.template.manage') OR has_permission(tenant_id,'onboarding.create')));
CREATE POLICY onboarding_template_versions_insert ON onboarding_template_versions FOR INSERT WITH CHECK(has_permission(tenant_id,'onboarding.template.manage'));
GRANT SELECT,INSERT ON onboarding_template_versions TO hrerp_app;

ALTER TABLE onboarding_template_tasks ENABLE ROW LEVEL SECURITY;
ALTER TABLE onboarding_template_tasks FORCE ROW LEVEL SECURITY;
CREATE POLICY onboarding_template_tasks_read ON onboarding_template_tasks FOR SELECT USING(authenticated_tenant(tenant_id) AND (
 has_permission(tenant_id,'onboarding.view') OR has_permission(tenant_id,'onboarding.template.manage') OR has_permission(tenant_id,'onboarding.create')));
CREATE POLICY onboarding_template_tasks_insert ON onboarding_template_tasks FOR INSERT WITH CHECK(has_permission(tenant_id,'onboarding.template.manage'));
GRANT SELECT,INSERT ON onboarding_template_tasks TO hrerp_app;

CREATE POLICY template_update ON onboarding_templates FOR UPDATE USING(has_permission(tenant_id,'onboarding.template.manage')) WITH CHECK(has_permission(tenant_id,'onboarding.template.manage'));
GRANT UPDATE ON onboarding_templates TO hrerp_app;

ALTER TABLE onboarding_instances ENABLE ROW LEVEL SECURITY;
ALTER TABLE onboarding_instances FORCE ROW LEVEL SECURITY;
ALTER TABLE onboarding_tasks ENABLE ROW LEVEL SECURITY;
ALTER TABLE onboarding_tasks FORCE ROW LEVEL SECURITY;
CREATE POLICY tasks_read ON onboarding_tasks FOR SELECT USING(authenticated_tenant(tenant_id) AND (
 has_permission(tenant_id,'onboarding.view') OR own_employee(tenant_id,employee_id)
 OR owner_membership_id IN (SELECT id FROM tenant_memberships WHERE tenant_id=onboarding_tasks.tenant_id)));
CREATE POLICY instances_read ON onboarding_instances FOR SELECT USING(authenticated_tenant(tenant_id) AND (
 has_permission(tenant_id,'onboarding.view') OR own_employee(tenant_id,employee_id)
 OR assigned_hr_id IN (SELECT id FROM tenant_memberships WHERE tenant_id=onboarding_instances.tenant_id)
 OR EXISTS(SELECT 1 FROM onboarding_tasks ot WHERE ot.tenant_id=onboarding_instances.tenant_id AND ot.instance_id=onboarding_instances.id
   AND ot.owner_membership_id IN(SELECT id FROM tenant_memberships WHERE tenant_id=onboarding_instances.tenant_id))));
CREATE POLICY instances_insert ON onboarding_instances FOR INSERT WITH CHECK(has_permission(tenant_id,'onboarding.create'));
CREATE POLICY instances_update ON onboarding_instances FOR UPDATE USING(
 has_permission(tenant_id,'onboarding.complete') OR has_permission(tenant_id,'onboarding.task.update')
 OR has_permission(tenant_id,'onboarding.task.verify') OR has_permission(tenant_id,'ess.onboarding.task.update'))
 WITH CHECK(authenticated_tenant(tenant_id));
CREATE POLICY tasks_insert ON onboarding_tasks FOR INSERT WITH CHECK(has_permission(tenant_id,'onboarding.create'));
CREATE POLICY tasks_update ON onboarding_tasks FOR UPDATE USING(authenticated_tenant(tenant_id) AND (
 has_permission(tenant_id,'onboarding.task.verify') OR has_permission(tenant_id,'onboarding.complete')
 OR (has_permission(tenant_id,'onboarding.task.update') AND owner_membership_id IN(SELECT id FROM tenant_memberships WHERE tenant_id=onboarding_tasks.tenant_id))
 OR (has_permission(tenant_id,'ess.onboarding.task.update') AND own_employee(tenant_id,employee_id) AND owner_membership_id IN(SELECT id FROM tenant_memberships WHERE tenant_id=onboarding_tasks.tenant_id))))
 WITH CHECK(authenticated_tenant(tenant_id));
GRANT SELECT,INSERT,UPDATE ON onboarding_instances,onboarding_tasks TO hrerp_app;
ALTER TABLE onboarding_actions ENABLE ROW LEVEL SECURITY;
ALTER TABLE onboarding_actions FORCE ROW LEVEL SECURITY;
CREATE POLICY actions_read ON onboarding_actions FOR SELECT USING(authenticated_tenant(tenant_id) AND EXISTS(SELECT 1 FROM onboarding_instances i WHERE i.tenant_id=onboarding_actions.tenant_id AND i.id=onboarding_actions.instance_id));
CREATE POLICY actions_insert ON onboarding_actions FOR INSERT WITH CHECK(authenticated_tenant(tenant_id) AND (
 has_permission(tenant_id,'onboarding.create') OR has_permission(tenant_id,'onboarding.task.update')
 OR has_permission(tenant_id,'onboarding.task.verify') OR has_permission(tenant_id,'onboarding.complete') OR has_permission(tenant_id,'ess.onboarding.task.update')));
GRANT SELECT,INSERT ON onboarding_actions TO hrerp_app;

