-- ESS reuses the existing identity and employee model. No user roles are auto-granted.
INSERT INTO permissions(code,module) VALUES
('employee.account.manage','identity'),('ess.dashboard.view','ess'),('ess.profile.view','ess'),
('ess.profile.update','ess'),('ess.onboarding.view','ess'),('ess.onboarding.task.update','ess'),
('notification.view','shared'),
('onboarding.view','onboarding'),('onboarding.create','onboarding'),('onboarding.template.manage','onboarding'),
('onboarding.task.update','onboarding'),('onboarding.task.verify','onboarding'),('onboarding.complete','onboarding')
ON CONFLICT DO NOTHING;
ALTER TABLE tenant_memberships DROP CONSTRAINT tenant_memberships_access_scope_check;
ALTER TABLE tenant_memberships ADD CONSTRAINT tenant_memberships_access_scope_check
 CHECK(access_scope IN ('TENANT','ASSIGNED_BRANCHES','LEGAL_ENTITY','OWN'));

CREATE TABLE employee_user_links(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,employee_id uuid NOT NULL,membership_id uuid NOT NULL,
 status varchar(10) NOT NULL CHECK(status IN ('ACTIVE','INACTIVE')),
 created_at timestamptz NOT NULL DEFAULT now(),updated_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(tenant_id,id),
 FOREIGN KEY(tenant_id,employee_id) REFERENCES employees(tenant_id,id),
 FOREIGN KEY(tenant_id,membership_id) REFERENCES tenant_memberships(tenant_id,id)
);
CREATE UNIQUE INDEX one_employee_link_idx ON employee_user_links(tenant_id,employee_id) WHERE status='ACTIVE';
CREATE UNIQUE INDEX one_membership_link_idx ON employee_user_links(tenant_id,membership_id) WHERE status='ACTIVE';
ALTER TABLE employee_user_links ENABLE ROW LEVEL SECURITY;
ALTER TABLE employee_user_links FORCE ROW LEVEL SECURITY;
CREATE POLICY link_read ON employee_user_links FOR SELECT USING(authenticated_tenant(tenant_id) AND (
 membership_id IN (SELECT id FROM tenant_memberships WHERE tenant_id=employee_user_links.tenant_id)
 OR has_permission(tenant_id,'employee.account.manage') OR has_permission(tenant_id,'onboarding.view') OR has_permission(tenant_id,'onboarding.create')));
CREATE POLICY link_insert ON employee_user_links FOR INSERT WITH CHECK(has_permission(tenant_id,'employee.account.manage'));
CREATE POLICY link_update ON employee_user_links FOR UPDATE USING(has_permission(tenant_id,'employee.account.manage')) WITH CHECK(has_permission(tenant_id,'employee.account.manage'));
GRANT SELECT,INSERT,UPDATE ON employee_user_links TO hrerp_app;

CREATE FUNCTION own_employee(row_tenant uuid,row_employee uuid) RETURNS boolean
LANGUAGE sql STABLE SECURITY INVOKER SET search_path=pg_catalog,public AS $$
 SELECT public.authenticated_tenant(row_tenant) AND EXISTS(
 SELECT 1 FROM public.employee_user_links l JOIN public.tenant_memberships m
 ON m.tenant_id=l.tenant_id AND m.id=l.membership_id
 WHERE l.tenant_id=row_tenant AND l.employee_id=row_employee AND l.status='ACTIVE' AND m.status='ACTIVE')
$$;
REVOKE ALL ON FUNCTION own_employee(uuid,uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION own_employee(uuid,uuid) TO hrerp_app;
-- m is filtered to the verified identity by its existing RLS policy.

CREATE POLICY employees_ess_read ON employees FOR SELECT USING(own_employee(tenant_id,id) AND has_permission(tenant_id,'ess.profile.view'));

CREATE POLICY employee_employments_ess_read ON employee_employments FOR SELECT USING(own_employee(tenant_id,employee_id) AND has_permission(tenant_id,'ess.profile.view'));

CREATE POLICY employee_assignments_ess_read ON employee_assignments FOR SELECT USING(own_employee(tenant_id,employee_id) AND has_permission(tenant_id,'ess.profile.view'));

CREATE POLICY employee_personal_details_ess_read ON employee_personal_details FOR SELECT USING(own_employee(tenant_id,employee_id) AND has_permission(tenant_id,'ess.profile.view'));

CREATE POLICY employee_addresses_ess_read ON employee_addresses FOR SELECT USING(own_employee(tenant_id,employee_id) AND has_permission(tenant_id,'ess.profile.view'));

CREATE POLICY employee_emergency_contacts_ess_read ON employee_emergency_contacts FOR SELECT USING(own_employee(tenant_id,employee_id) AND has_permission(tenant_id,'ess.profile.view'));
CREATE POLICY employees_ess_update ON employees FOR UPDATE USING(own_employee(tenant_id,id) AND has_permission(tenant_id,'ess.profile.update')) WITH CHECK(own_employee(tenant_id,id) AND has_permission(tenant_id,'ess.profile.update'));
CREATE POLICY employee_personal_details_ess_update ON employee_personal_details FOR UPDATE USING(own_employee(tenant_id,employee_id) AND has_permission(tenant_id,'ess.profile.update')) WITH CHECK(own_employee(tenant_id,employee_id) AND has_permission(tenant_id,'ess.profile.update'));
CREATE POLICY employee_personal_details_ess_insert ON employee_personal_details FOR INSERT WITH CHECK(own_employee(tenant_id,employee_id) AND has_permission(tenant_id,'ess.profile.update'));
CREATE POLICY employee_addresses_ess_update ON employee_addresses FOR UPDATE USING(own_employee(tenant_id,employee_id) AND has_permission(tenant_id,'ess.profile.update')) WITH CHECK(own_employee(tenant_id,employee_id) AND has_permission(tenant_id,'ess.profile.update'));
CREATE POLICY employee_addresses_ess_insert ON employee_addresses FOR INSERT WITH CHECK(own_employee(tenant_id,employee_id) AND has_permission(tenant_id,'ess.profile.update'));
CREATE POLICY employee_addresses_ess_delete ON employee_addresses FOR DELETE USING(own_employee(tenant_id,employee_id) AND has_permission(tenant_id,'ess.profile.update'));
CREATE POLICY employee_emergency_contacts_ess_update ON employee_emergency_contacts FOR UPDATE USING(own_employee(tenant_id,employee_id) AND has_permission(tenant_id,'ess.profile.update')) WITH CHECK(own_employee(tenant_id,employee_id) AND has_permission(tenant_id,'ess.profile.update'));
CREATE POLICY employee_emergency_contacts_ess_insert ON employee_emergency_contacts FOR INSERT WITH CHECK(own_employee(tenant_id,employee_id) AND has_permission(tenant_id,'ess.profile.update'));
CREATE POLICY employee_emergency_contacts_ess_delete ON employee_emergency_contacts FOR DELETE USING(own_employee(tenant_id,employee_id) AND has_permission(tenant_id,'ess.profile.update'));

CREATE TABLE ess_field_policies(
 tenant_id uuid NOT NULL REFERENCES tenants(id),field_key varchar(40) NOT NULL,
 policy varchar(30) NOT NULL CHECK(policy IN ('READ_ONLY','DIRECT_EDIT','APPROVAL_REQUIRED')),
 CHECK(field_key IN ('mobileNumber','alternateMobile','personalEmail','addresses','emergencyContacts')),
 PRIMARY KEY(tenant_id,field_key)
);
ALTER TABLE ess_field_policies ENABLE ROW LEVEL SECURITY;
ALTER TABLE ess_field_policies FORCE ROW LEVEL SECURITY;
CREATE POLICY ess_policy_read ON ess_field_policies FOR SELECT USING(authenticated_tenant(tenant_id));
CREATE POLICY ess_policy_insert ON ess_field_policies FOR INSERT WITH CHECK(has_permission(tenant_id,'configuration.manage'));
CREATE POLICY ess_policy_update ON ess_field_policies FOR UPDATE USING(has_permission(tenant_id,'configuration.manage')) WITH CHECK(has_permission(tenant_id,'configuration.manage'));
GRANT SELECT,INSERT,UPDATE ON ess_field_policies TO hrerp_app;

CREATE TABLE employee_profile_change_events(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,employee_id uuid NOT NULL,
 changed_fields text[] NOT NULL,actor_id uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),
 FOREIGN KEY(tenant_id,employee_id) REFERENCES employees(tenant_id,id),
 FOREIGN KEY(tenant_id,actor_id) REFERENCES tenant_memberships(tenant_id,user_id)
);
ALTER TABLE employee_profile_change_events ENABLE ROW LEVEL SECURITY;
ALTER TABLE employee_profile_change_events FORCE ROW LEVEL SECURITY;
CREATE POLICY own_change_read ON employee_profile_change_events FOR SELECT USING(authenticated_tenant(tenant_id) AND (has_permission(tenant_id,'employee.personal.view') OR own_employee(tenant_id,employee_id)));
CREATE POLICY own_change_insert ON employee_profile_change_events FOR INSERT WITH CHECK(own_employee(tenant_id,employee_id) AND has_permission(tenant_id,'ess.profile.update'));
GRANT SELECT,INSERT ON employee_profile_change_events TO hrerp_app;

CREATE TABLE notifications(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,recipient_id uuid NOT NULL,event_type varchar(100) NOT NULL,
 title varchar(200) NOT NULL,message varchar(1000) NOT NULL,target_path varchar(300) NOT NULL,
 deduplication_key varchar(200) NOT NULL,read_at timestamptz,created_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(tenant_id,deduplication_key),FOREIGN KEY(tenant_id,recipient_id) REFERENCES tenant_memberships(tenant_id,id)
);
CREATE INDEX notification_recipient_idx ON notifications(tenant_id,recipient_id,created_at DESC);
ALTER TABLE notifications ENABLE ROW LEVEL SECURITY;
ALTER TABLE notifications FORCE ROW LEVEL SECURITY;
CREATE POLICY notification_own_read ON notifications FOR SELECT USING(authenticated_tenant(tenant_id) AND recipient_id IN (SELECT id FROM tenant_memberships WHERE tenant_id=notifications.tenant_id));
CREATE POLICY notification_own_update ON notifications FOR UPDATE USING(authenticated_tenant(tenant_id) AND recipient_id IN (SELECT id FROM tenant_memberships WHERE tenant_id=notifications.tenant_id)) WITH CHECK(authenticated_tenant(tenant_id) AND recipient_id IN (SELECT id FROM tenant_memberships WHERE tenant_id=notifications.tenant_id));
CREATE POLICY notification_event_insert ON notifications FOR INSERT WITH CHECK(authenticated_tenant(tenant_id) AND (
 has_permission(tenant_id,'onboarding.create') OR has_permission(tenant_id,'onboarding.task.update')
 OR has_permission(tenant_id,'onboarding.task.verify') OR has_permission(tenant_id,'onboarding.complete')
 OR has_permission(tenant_id,'ess.onboarding.task.update')));
GRANT SELECT,INSERT,UPDATE(read_at) ON notifications TO hrerp_app;

