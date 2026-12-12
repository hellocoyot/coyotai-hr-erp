INSERT INTO permissions(code,module) VALUES('recruitment.assessment.manage','recruitment'),('recruitment.assessment.evaluate','recruitment'),('recruitment.assessment.view','recruitment');
ALTER TABLE recruitment_definitions DROP CONSTRAINT recruitment_definitions_kind_check;
ALTER TABLE recruitment_definitions ADD CHECK(kind IN('SOURCE','HIRING_REASON','PIPELINE','ROUND','SCORECARD','ASSESSMENT'));
CREATE POLICY assessment_definition_read ON recruitment_definitions FOR SELECT USING(authenticated_tenant(tenant_id) AND kind='ASSESSMENT' AND (has_permission(tenant_id,'recruitment.assessment.evaluate') OR has_permission(tenant_id,'recruitment.assessment.view')));
CREATE POLICY assessment_definition_version_read ON recruitment_definition_versions FOR SELECT USING((has_permission(tenant_id,'recruitment.assessment.evaluate') OR has_permission(tenant_id,'recruitment.assessment.view')) AND EXISTS(SELECT 1 FROM recruitment_definitions d WHERE d.tenant_id=recruitment_definition_versions.tenant_id AND d.id=definition_id AND d.kind='ASSESSMENT'));
CREATE TABLE candidate_assessments(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,request_key uuid NOT NULL,creation_fingerprint varchar(64) NOT NULL,
 application_id uuid NOT NULL,candidate_id uuid NOT NULL,candidate_name varchar(250) NOT NULL,candidate_code varchar(40) NOT NULL,job_title varchar(200) NOT NULL,
 legal_entity_id uuid NOT NULL,branch_id uuid NOT NULL,template_version_id uuid NOT NULL,evaluator_id uuid NOT NULL,coordinator_id uuid NOT NULL,
 start_at timestamptz NOT NULL,end_at timestamptz NOT NULL,time_zone varchar(100) NOT NULL,mandatory boolean NOT NULL,instructions varchar(4000) NOT NULL,
 supersedes_id uuid,status varchar(20) NOT NULL CHECK(status IN('ASSIGNED','COMPLETED','CANCELLED')),outcome varchar(15) NOT NULL CHECK(outcome IN('PENDING','PASSED','FAILED','CANCELLED')),
 version bigint NOT NULL DEFAULT 0,created_by uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),CHECK(end_at>start_at),
 UNIQUE(tenant_id,id),UNIQUE(tenant_id,request_key),UNIQUE(tenant_id,supersedes_id),
 FOREIGN KEY(tenant_id,application_id) REFERENCES candidate_applications(tenant_id,id),FOREIGN KEY(tenant_id,candidate_id) REFERENCES candidates(tenant_id,id),
 FOREIGN KEY(tenant_id,legal_entity_id) REFERENCES legal_entities(tenant_id,id),FOREIGN KEY(tenant_id,branch_id) REFERENCES branches(tenant_id,id),
 FOREIGN KEY(tenant_id,template_version_id) REFERENCES recruitment_definition_versions(tenant_id,id),FOREIGN KEY(tenant_id,evaluator_id) REFERENCES tenant_memberships(tenant_id,id),FOREIGN KEY(tenant_id,coordinator_id) REFERENCES tenant_memberships(tenant_id,id),
 FOREIGN KEY(tenant_id,supersedes_id) REFERENCES candidate_assessments(tenant_id,id),FOREIGN KEY(tenant_id,created_by) REFERENCES tenant_memberships(tenant_id,user_id)
);
CREATE TABLE candidate_assessment_results(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,assessment_id uuid NOT NULL,evaluator_id uuid NOT NULL,request_key uuid NOT NULL,creation_fingerprint varchar(64) NOT NULL,
 marks jsonb NOT NULL,total numeric(12,2) NOT NULL,passed boolean NOT NULL,comments varchar(4000) NOT NULL,created_by uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(tenant_id,assessment_id),UNIQUE(tenant_id,request_key),FOREIGN KEY(tenant_id,assessment_id) REFERENCES candidate_assessments(tenant_id,id),FOREIGN KEY(tenant_id,evaluator_id) REFERENCES tenant_memberships(tenant_id,id),FOREIGN KEY(tenant_id,created_by) REFERENCES tenant_memberships(tenant_id,user_id)
);
CREATE TABLE candidate_assessment_events(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,assessment_id uuid NOT NULL,action varchar(40) NOT NULL,reason varchar(1000) NOT NULL,previous_value jsonb,next_value jsonb NOT NULL,actor_id uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),
 FOREIGN KEY(tenant_id,assessment_id) REFERENCES candidate_assessments(tenant_id,id),FOREIGN KEY(tenant_id,actor_id) REFERENCES tenant_memberships(tenant_id,user_id)
);
ALTER TABLE candidate_assessments ENABLE ROW LEVEL SECURITY;ALTER TABLE candidate_assessments FORCE ROW LEVEL SECURITY;
CREATE POLICY assessment_read ON candidate_assessments FOR SELECT USING(authenticated_tenant(tenant_id) AND ((time_scope(tenant_id,branch_id,legal_entity_id) AND (has_permission(tenant_id,'recruitment.candidate.view') OR has_permission(tenant_id,'recruitment.assessment.manage') OR has_permission(tenant_id,'recruitment.assessment.view'))) OR (has_permission(tenant_id,'recruitment.assessment.evaluate') AND evaluator_id IN(SELECT id FROM tenant_memberships WHERE tenant_id=candidate_assessments.tenant_id))));
CREATE POLICY assessment_insert ON candidate_assessments FOR INSERT WITH CHECK(time_scope(tenant_id,branch_id,legal_entity_id) AND has_permission(tenant_id,'recruitment.assessment.manage') AND status='ASSIGNED' AND outcome='PENDING');
CREATE POLICY assessment_update ON candidate_assessments FOR UPDATE USING(time_scope(tenant_id,branch_id,legal_entity_id) AND has_permission(tenant_id,'recruitment.assessment.manage')) WITH CHECK(authenticated_tenant(tenant_id));
CREATE POLICY assessment_evaluator_update ON candidate_assessments FOR UPDATE USING(has_permission(tenant_id,'recruitment.assessment.evaluate') AND evaluator_id IN(SELECT id FROM tenant_memberships WHERE tenant_id=candidate_assessments.tenant_id)) WITH CHECK(authenticated_tenant(tenant_id) AND status='COMPLETED' AND outcome IN('PASSED','FAILED'));
GRANT SELECT,INSERT,UPDATE(start_at,end_at,time_zone,instructions,status,outcome,version) ON candidate_assessments TO hrerp_app;
ALTER TABLE candidate_assessment_results ENABLE ROW LEVEL SECURITY;ALTER TABLE candidate_assessment_results FORCE ROW LEVEL SECURITY;
CREATE POLICY assessment_result_read ON candidate_assessment_results FOR SELECT USING(authenticated_tenant(tenant_id) AND ((has_permission(tenant_id,'recruitment.assessment.evaluate') AND evaluator_id IN(SELECT id FROM tenant_memberships WHERE tenant_id=candidate_assessment_results.tenant_id)) OR (has_permission(tenant_id,'recruitment.assessment.view') AND EXISTS(SELECT 1 FROM candidate_assessments a WHERE a.tenant_id=candidate_assessment_results.tenant_id AND a.id=assessment_id AND time_scope(a.tenant_id,a.branch_id,a.legal_entity_id)))));
CREATE POLICY assessment_result_insert ON candidate_assessment_results FOR INSERT WITH CHECK(has_permission(tenant_id,'recruitment.assessment.evaluate') AND evaluator_id IN(SELECT id FROM tenant_memberships WHERE tenant_id=candidate_assessment_results.tenant_id) AND EXISTS(SELECT 1 FROM candidate_assessments a WHERE a.tenant_id=candidate_assessment_results.tenant_id AND a.id=assessment_id AND a.evaluator_id=candidate_assessment_results.evaluator_id AND a.status='ASSIGNED'));
GRANT SELECT,INSERT ON candidate_assessment_results TO hrerp_app;
ALTER TABLE candidate_assessment_events ENABLE ROW LEVEL SECURITY;ALTER TABLE candidate_assessment_events FORCE ROW LEVEL SECURITY;
CREATE POLICY assessment_event_read ON candidate_assessment_events FOR SELECT USING(EXISTS(SELECT 1 FROM candidate_assessments a WHERE a.tenant_id=candidate_assessment_events.tenant_id AND a.id=assessment_id));
CREATE POLICY assessment_event_insert ON candidate_assessment_events FOR INSERT WITH CHECK(authenticated_tenant(tenant_id) AND (has_permission(tenant_id,'recruitment.assessment.manage') OR has_permission(tenant_id,'recruitment.assessment.evaluate')) AND EXISTS(SELECT 1 FROM candidate_assessments a WHERE a.tenant_id=candidate_assessment_events.tenant_id AND a.id=assessment_id));
GRANT SELECT,INSERT ON candidate_assessment_events TO hrerp_app;
CREATE POLICY assessment_notice ON notifications FOR INSERT WITH CHECK(authenticated_tenant(tenant_id) AND (has_permission(tenant_id,'recruitment.assessment.manage') OR has_permission(tenant_id,'recruitment.assessment.evaluate')));
CREATE INDEX assessment_application_idx ON candidate_assessments(tenant_id,application_id,status);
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
  AND p.permission_code IN ('employee.account.manage','onboarding.create','onboarding.template.manage','workflow.manage','recruitment.job.manage','recruitment.interview.schedule','recruitment.assessment.manage')
 ) THEN RAISE insufficient_privilege USING MESSAGE='Membership directory access denied'; END IF;
 RETURN QUERY SELECT m.id,u.display_name,m.status FROM public.tenant_memberships m JOIN public.user_accounts u ON u.id=m.user_id
 WHERE m.tenant_id=selected_tenant AND m.status='ACTIVE' AND u.status='ACTIVE' ORDER BY u.display_name,m.id;
END $$;

