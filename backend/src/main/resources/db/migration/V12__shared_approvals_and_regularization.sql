INSERT INTO permissions(code,module) VALUES
 ('workflow.view','workflow'),('workflow.manage','workflow'),('workflow.act','workflow'),
 ('ess.attendance.regularize','attendance');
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
  AND p.permission_code IN ('employee.account.manage','onboarding.create','onboarding.template.manage','workflow.manage')
 ) THEN RAISE insufficient_privilege USING MESSAGE='Membership directory access denied'; END IF;
 RETURN QUERY SELECT m.id,u.display_name,m.status FROM public.tenant_memberships m JOIN public.user_accounts u ON u.id=m.user_id
 WHERE m.tenant_id=selected_tenant AND m.status='ACTIVE' AND u.status='ACTIVE' ORDER BY u.display_name,m.id;
END $$;
CREATE TABLE workflow_routes(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL REFERENCES tenants(id),code varchar(40) NOT NULL,name varchar(200) NOT NULL,
 domain varchar(30) NOT NULL CHECK(domain IN ('REGULARIZATION','LEAVE','LEAVE_CANCELLATION','OVERTIME','COMP_OFF')),
 latest_version integer NOT NULL,status varchar(10) NOT NULL DEFAULT 'ACTIVE' CHECK(status IN ('ACTIVE','INACTIVE')),
 UNIQUE(tenant_id,id),UNIQUE(tenant_id,code)
);
CREATE TABLE workflow_route_versions(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,route_id uuid NOT NULL,version integer NOT NULL,
 approvers uuid[] NOT NULL CHECK(cardinality(approvers) BETWEEN 1 AND 5),effective_from date NOT NULL,
 UNIQUE(tenant_id,id),UNIQUE(tenant_id,route_id,version),FOREIGN KEY(tenant_id,route_id) REFERENCES workflow_routes(tenant_id,id)
);
CREATE TABLE workflow_instances(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,route_version_id uuid NOT NULL,domain varchar(30) NOT NULL,
 resource_id uuid NOT NULL,employee_id uuid NOT NULL,branch_id uuid NOT NULL,legal_entity_id uuid NOT NULL,
 requester_id uuid NOT NULL,approvers uuid[] NOT NULL,current_step integer NOT NULL DEFAULT 0,
 title varchar(200) NOT NULL,status varchar(20) NOT NULL CHECK(status IN ('PENDING','APPROVED','REJECTED','CANCELLED')),
 version bigint NOT NULL DEFAULT 0,created_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(tenant_id,id),UNIQUE(tenant_id,domain,resource_id),
 FOREIGN KEY(tenant_id,route_version_id) REFERENCES workflow_route_versions(tenant_id,id),
 FOREIGN KEY(tenant_id,employee_id) REFERENCES employees(tenant_id,id),
 FOREIGN KEY(tenant_id,branch_id) REFERENCES branches(tenant_id,id),
 FOREIGN KEY(tenant_id,legal_entity_id) REFERENCES legal_entities(tenant_id,id),
 FOREIGN KEY(tenant_id,requester_id) REFERENCES tenant_memberships(tenant_id,id)
);
CREATE TABLE workflow_actions(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,instance_id uuid NOT NULL,step integer NOT NULL,
 action varchar(20) NOT NULL,comments varchar(1000) NOT NULL,actor_id uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),
 FOREIGN KEY(tenant_id,instance_id) REFERENCES workflow_instances(tenant_id,id),
 FOREIGN KEY(tenant_id,actor_id) REFERENCES tenant_memberships(tenant_id,user_id)
);
DO $$ DECLARE tab text; BEGIN
 FOREACH tab IN ARRAY ARRAY['workflow_routes','workflow_route_versions'] LOOP
  EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY',tab);EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY',tab);
  EXECUTE format('CREATE POLICY route_read ON %I FOR SELECT USING(authenticated_tenant(tenant_id))',tab);
  EXECUTE format('CREATE POLICY route_insert ON %I FOR INSERT WITH CHECK(has_permission(tenant_id,''workflow.manage'') AND time_scope(tenant_id,NULL,NULL))',tab);
  EXECUTE format('GRANT SELECT,INSERT ON %I TO hrerp_app',tab);
 END LOOP;
END $$;
CREATE POLICY route_update ON workflow_routes FOR UPDATE USING(has_permission(tenant_id,'workflow.manage') AND time_scope(tenant_id,NULL,NULL)) WITH CHECK(authenticated_tenant(tenant_id));
GRANT UPDATE ON workflow_routes TO hrerp_app;
ALTER TABLE workflow_instances ENABLE ROW LEVEL SECURITY;ALTER TABLE workflow_instances FORCE ROW LEVEL SECURITY;
CREATE POLICY workflow_read ON workflow_instances FOR SELECT USING(authenticated_tenant(tenant_id) AND (
 requester_id IN(SELECT id FROM tenant_memberships WHERE tenant_id=workflow_instances.tenant_id)
 OR (has_permission(tenant_id,'workflow.view') AND time_scope(tenant_id,branch_id,legal_entity_id))));
CREATE POLICY workflow_insert ON workflow_instances FOR INSERT WITH CHECK(authenticated_tenant(tenant_id) AND requester_id IN(SELECT id FROM tenant_memberships WHERE tenant_id=workflow_instances.tenant_id));
CREATE POLICY workflow_update ON workflow_instances FOR UPDATE USING(has_permission(tenant_id,'workflow.act') AND time_scope(tenant_id,branch_id,legal_entity_id)) WITH CHECK(authenticated_tenant(tenant_id));
GRANT SELECT,INSERT,UPDATE ON workflow_instances TO hrerp_app;
ALTER TABLE workflow_actions ENABLE ROW LEVEL SECURITY;ALTER TABLE workflow_actions FORCE ROW LEVEL SECURITY;
CREATE POLICY workflow_action_read ON workflow_actions FOR SELECT USING(EXISTS(SELECT 1 FROM workflow_instances w WHERE w.tenant_id=workflow_actions.tenant_id AND w.id=instance_id));
CREATE POLICY workflow_action_insert ON workflow_actions FOR INSERT WITH CHECK(authenticated_tenant(tenant_id));
GRANT SELECT,INSERT ON workflow_actions TO hrerp_app;

CREATE TABLE attendance_regularization_requests(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,schedule_id uuid NOT NULL,employee_id uuid NOT NULL,request_key uuid NOT NULL,
 route_version_id uuid NOT NULL,punch_type varchar(10) NOT NULL CHECK(punch_type IN ('IN','OUT')),
 occurred_at timestamptz NOT NULL,reason varchar(1000) NOT NULL,
 status varchar(20) NOT NULL CHECK(status IN ('PENDING','APPROVED','REJECTED')),
 created_by uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(tenant_id,id),UNIQUE(tenant_id,employee_id,request_key),
 FOREIGN KEY(tenant_id,schedule_id) REFERENCES employee_shift_occurrences(tenant_id,id),
 FOREIGN KEY(tenant_id,employee_id) REFERENCES employees(tenant_id,id),
 FOREIGN KEY(tenant_id,route_version_id) REFERENCES workflow_route_versions(tenant_id,id),
 FOREIGN KEY(tenant_id,created_by) REFERENCES tenant_memberships(tenant_id,user_id)
);
CREATE UNIQUE INDEX regularization_pending_idx ON attendance_regularization_requests(tenant_id,schedule_id,punch_type) WHERE status='PENDING';
CREATE TABLE attendance_adjustments(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,schedule_id uuid NOT NULL,request_id uuid NOT NULL,
 punch_type varchar(10) NOT NULL,occurred_at timestamptz NOT NULL,approved_by uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(tenant_id,request_id),
 FOREIGN KEY(tenant_id,schedule_id) REFERENCES employee_shift_occurrences(tenant_id,id),
 FOREIGN KEY(tenant_id,request_id) REFERENCES attendance_regularization_requests(tenant_id,id),
 FOREIGN KEY(tenant_id,approved_by) REFERENCES tenant_memberships(tenant_id,user_id)
);
DO $$ DECLARE tab text; BEGIN
 FOREACH tab IN ARRAY ARRAY['attendance_regularization_requests','attendance_adjustments'] LOOP
  EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY',tab);EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY',tab);
  EXECUTE format('CREATE POLICY regularization_read ON %I FOR SELECT USING(authenticated_tenant(tenant_id) AND EXISTS(SELECT 1 FROM employee_shift_occurrences s WHERE s.tenant_id=%I.tenant_id AND s.id=%I.schedule_id))',tab,tab,tab);
  EXECUTE format('GRANT SELECT,INSERT ON %I TO hrerp_app',tab);
 END LOOP;
END $$;
CREATE POLICY regularization_insert ON attendance_regularization_requests FOR INSERT WITH CHECK(has_permission(tenant_id,'ess.attendance.regularize') AND own_employee(tenant_id,employee_id));
CREATE POLICY regularization_update ON attendance_regularization_requests FOR UPDATE USING(has_permission(tenant_id,'workflow.act')) WITH CHECK(authenticated_tenant(tenant_id));
CREATE POLICY adjustment_insert ON attendance_adjustments FOR INSERT WITH CHECK(has_permission(tenant_id,'workflow.act') AND EXISTS(SELECT 1 FROM attendance_regularization_requests r WHERE r.tenant_id=attendance_adjustments.tenant_id AND r.id=request_id AND r.status='APPROVED'));
GRANT UPDATE ON attendance_regularization_requests TO hrerp_app;
CREATE POLICY correction_result_insert ON attendance_daily_records FOR INSERT WITH CHECK(has_permission(tenant_id,'workflow.act') AND EXISTS(SELECT 1 FROM employee_shift_occurrences s WHERE s.tenant_id=attendance_daily_records.tenant_id AND s.id=schedule_id AND time_scope(s.tenant_id,s.branch_id,s.legal_entity_id)));
CREATE TRIGGER protect_adjustment BEFORE INSERT ON attendance_adjustments FOR EACH ROW EXECUTE FUNCTION protect_finalized_time();
CREATE POLICY approval_schedule_read ON employee_shift_occurrences FOR SELECT USING(has_permission(tenant_id,'workflow.view') AND time_scope(tenant_id,branch_id,legal_entity_id));
CREATE POLICY notification_workflow_insert ON notifications FOR INSERT WITH CHECK(authenticated_tenant(tenant_id) AND (has_permission(tenant_id,'workflow.act') OR has_permission(tenant_id,'ess.attendance.regularize')));
