INSERT INTO permissions(code,module) VALUES('recruitment.evaluation.view','recruitment');
CREATE POLICY evaluation_definition_read ON recruitment_definitions FOR SELECT USING(authenticated_tenant(tenant_id) AND kind IN('ROUND','SCORECARD') AND has_permission(tenant_id,'recruitment.evaluation.view'));
CREATE POLICY evaluation_definition_version_read ON recruitment_definition_versions FOR SELECT USING(has_permission(tenant_id,'recruitment.evaluation.view') AND EXISTS(SELECT 1 FROM recruitment_definitions d WHERE d.tenant_id=recruitment_definition_versions.tenant_id AND d.id=definition_id AND d.kind IN('ROUND','SCORECARD')));
CREATE TABLE recruitment_interviews(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,request_key uuid NOT NULL,creation_fingerprint varchar(64) NOT NULL,
 application_id uuid NOT NULL,candidate_id uuid NOT NULL,job_id uuid NOT NULL,supersedes_id uuid,candidate_name varchar(250) NOT NULL,candidate_code varchar(40) NOT NULL,job_title varchar(200) NOT NULL,
 legal_entity_id uuid NOT NULL,branch_id uuid NOT NULL,round_version_id uuid NOT NULL,scorecard_version_id uuid NOT NULL,title varchar(200) NOT NULL,
 start_at timestamptz NOT NULL,end_at timestamptz NOT NULL,time_zone varchar(100) NOT NULL,mode varchar(20) NOT NULL CHECK(mode IN('IN_PERSON','ONLINE','PHONE')),
 location varchar(2000) NOT NULL,coordinator_id uuid NOT NULL,instructions varchar(4000) NOT NULL,mandatory boolean NOT NULL,panel_count integer NOT NULL CHECK(panel_count BETWEEN 1 AND 10),
 status varchar(20) NOT NULL CHECK(status IN('SCHEDULED','HELD','COMPLETED','NO_SHOW','CANCELLED')),version bigint NOT NULL DEFAULT 0,
 created_by uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),CHECK(end_at>start_at),UNIQUE(tenant_id,id),UNIQUE(tenant_id,id,legal_entity_id,branch_id),UNIQUE(tenant_id,request_key),UNIQUE(tenant_id,supersedes_id),FOREIGN KEY(tenant_id,supersedes_id) REFERENCES recruitment_interviews(tenant_id,id),
 FOREIGN KEY(tenant_id,application_id) REFERENCES candidate_applications(tenant_id,id),FOREIGN KEY(tenant_id,candidate_id) REFERENCES candidates(tenant_id,id),
 FOREIGN KEY(tenant_id,job_id) REFERENCES job_openings(tenant_id,id),FOREIGN KEY(tenant_id,legal_entity_id) REFERENCES legal_entities(tenant_id,id),FOREIGN KEY(tenant_id,branch_id) REFERENCES branches(tenant_id,id),
 FOREIGN KEY(tenant_id,round_version_id) REFERENCES recruitment_definition_versions(tenant_id,id),FOREIGN KEY(tenant_id,scorecard_version_id) REFERENCES recruitment_definition_versions(tenant_id,id),
 FOREIGN KEY(tenant_id,coordinator_id) REFERENCES tenant_memberships(tenant_id,id),FOREIGN KEY(tenant_id,created_by) REFERENCES tenant_memberships(tenant_id,user_id)
);
CREATE TABLE recruitment_interview_panel(
 tenant_id uuid NOT NULL,interview_id uuid NOT NULL,membership_id uuid NOT NULL,display_name varchar(250) NOT NULL,legal_entity_id uuid NOT NULL,branch_id uuid NOT NULL,
 PRIMARY KEY(tenant_id,interview_id,membership_id),FOREIGN KEY(tenant_id,interview_id,legal_entity_id,branch_id) REFERENCES recruitment_interviews(tenant_id,id,legal_entity_id,branch_id),FOREIGN KEY(tenant_id,membership_id) REFERENCES tenant_memberships(tenant_id,id),
 FOREIGN KEY(tenant_id,legal_entity_id) REFERENCES legal_entities(tenant_id,id),FOREIGN KEY(tenant_id,branch_id) REFERENCES branches(tenant_id,id)
);
CREATE TABLE recruitment_interview_evaluations(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,interview_id uuid NOT NULL,membership_id uuid NOT NULL,request_key uuid NOT NULL,creation_fingerprint varchar(64) NOT NULL,
 ratings jsonb NOT NULL,score numeric(12,4) NOT NULL,recommendation varchar(80) NOT NULL,feedback varchar(4000) NOT NULL,created_by uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(tenant_id,interview_id,membership_id),UNIQUE(tenant_id,request_key),FOREIGN KEY(tenant_id,interview_id,membership_id) REFERENCES recruitment_interview_panel(tenant_id,interview_id,membership_id),
 FOREIGN KEY(tenant_id,created_by) REFERENCES tenant_memberships(tenant_id,user_id)
);
-- Completion metadata is shared with assigned panel members without exposing other members' scores or feedback.
CREATE TABLE recruitment_interview_receipts(
 tenant_id uuid NOT NULL,interview_id uuid NOT NULL,membership_id uuid NOT NULL,submitted_at timestamptz NOT NULL DEFAULT now(),
 PRIMARY KEY(tenant_id,interview_id,membership_id),FOREIGN KEY(tenant_id,interview_id,membership_id) REFERENCES recruitment_interview_panel(tenant_id,interview_id,membership_id)
);
CREATE TABLE recruitment_interview_events(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,interview_id uuid NOT NULL,action varchar(40) NOT NULL,reason varchar(1000) NOT NULL,
 previous_value jsonb,next_value jsonb NOT NULL,actor_id uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),
 FOREIGN KEY(tenant_id,interview_id) REFERENCES recruitment_interviews(tenant_id,id),FOREIGN KEY(tenant_id,actor_id) REFERENCES tenant_memberships(tenant_id,user_id)
);
CREATE INDEX interview_window_idx ON recruitment_interviews(tenant_id,start_at,end_at) WHERE status IN('SCHEDULED','HELD');
CREATE INDEX interview_application_idx ON recruitment_interviews(tenant_id,application_id,status);
ALTER TABLE recruitment_interview_panel ENABLE ROW LEVEL SECURITY;ALTER TABLE recruitment_interview_panel FORCE ROW LEVEL SECURITY;
CREATE POLICY panel_read ON recruitment_interview_panel FOR SELECT USING(authenticated_tenant(tenant_id) AND (membership_id IN(SELECT id FROM tenant_memberships WHERE tenant_id=recruitment_interview_panel.tenant_id) OR (time_scope(tenant_id,branch_id,legal_entity_id) AND (has_permission(tenant_id,'recruitment.candidate.view') OR has_permission(tenant_id,'recruitment.interview.schedule') OR has_permission(tenant_id,'recruitment.evaluation.view')))));
-- Parent scope is enforced by the composite FK. Do not query interviews here: its assigned-panel
-- SELECT policy queries this table and PostgreSQL detects recursion during panel INSERT.
CREATE POLICY panel_insert ON recruitment_interview_panel FOR INSERT WITH CHECK(time_scope(tenant_id,branch_id,legal_entity_id) AND has_permission(tenant_id,'recruitment.interview.schedule'));
GRANT SELECT,INSERT ON recruitment_interview_panel TO hrerp_app;
ALTER TABLE recruitment_interviews ENABLE ROW LEVEL SECURITY;ALTER TABLE recruitment_interviews FORCE ROW LEVEL SECURITY;
CREATE POLICY interview_read ON recruitment_interviews FOR SELECT USING(authenticated_tenant(tenant_id) AND ((time_scope(tenant_id,branch_id,legal_entity_id) AND (has_permission(tenant_id,'recruitment.candidate.view') OR has_permission(tenant_id,'recruitment.interview.schedule') OR has_permission(tenant_id,'recruitment.evaluation.view'))) OR (has_permission(tenant_id,'recruitment.interview.evaluate') AND EXISTS(SELECT 1 FROM recruitment_interview_panel p WHERE p.tenant_id=recruitment_interviews.tenant_id AND p.interview_id=recruitment_interviews.id AND p.membership_id IN(SELECT id FROM tenant_memberships WHERE tenant_id=recruitment_interviews.tenant_id)))));
CREATE POLICY interview_insert ON recruitment_interviews FOR INSERT WITH CHECK(time_scope(tenant_id,branch_id,legal_entity_id) AND has_permission(tenant_id,'recruitment.interview.schedule') AND status='SCHEDULED');
CREATE POLICY interview_update ON recruitment_interviews FOR UPDATE USING(time_scope(tenant_id,branch_id,legal_entity_id) AND has_permission(tenant_id,'recruitment.interview.schedule')) WITH CHECK(authenticated_tenant(tenant_id));
CREATE POLICY interview_completion ON recruitment_interviews FOR UPDATE USING(has_permission(tenant_id,'recruitment.interview.evaluate') AND EXISTS(SELECT 1 FROM recruitment_interview_panel p WHERE p.tenant_id=recruitment_interviews.tenant_id AND p.interview_id=recruitment_interviews.id AND p.membership_id IN(SELECT id FROM tenant_memberships WHERE tenant_id=recruitment_interviews.tenant_id))) WITH CHECK(authenticated_tenant(tenant_id) AND status='COMPLETED');
GRANT SELECT,INSERT,UPDATE(start_at,end_at,time_zone,location,status,version) ON recruitment_interviews TO hrerp_app;
ALTER TABLE recruitment_interview_evaluations ENABLE ROW LEVEL SECURITY;ALTER TABLE recruitment_interview_evaluations FORCE ROW LEVEL SECURITY;
CREATE POLICY evaluation_read ON recruitment_interview_evaluations FOR SELECT USING(authenticated_tenant(tenant_id) AND ((has_permission(tenant_id,'recruitment.interview.evaluate') AND membership_id IN(SELECT id FROM tenant_memberships WHERE tenant_id=recruitment_interview_evaluations.tenant_id)) OR (has_permission(tenant_id,'recruitment.evaluation.view') AND EXISTS(SELECT 1 FROM recruitment_interviews i WHERE i.tenant_id=recruitment_interview_evaluations.tenant_id AND i.id=interview_id AND time_scope(i.tenant_id,i.branch_id,i.legal_entity_id)))));
CREATE POLICY evaluation_insert ON recruitment_interview_evaluations FOR INSERT WITH CHECK(has_permission(tenant_id,'recruitment.interview.evaluate') AND membership_id IN(SELECT id FROM tenant_memberships WHERE tenant_id=recruitment_interview_evaluations.tenant_id) AND EXISTS(SELECT 1 FROM recruitment_interviews i WHERE i.tenant_id=recruitment_interview_evaluations.tenant_id AND i.id=interview_id AND i.status='HELD'));
GRANT SELECT,INSERT ON recruitment_interview_evaluations TO hrerp_app;
ALTER TABLE recruitment_interview_receipts ENABLE ROW LEVEL SECURITY;ALTER TABLE recruitment_interview_receipts FORCE ROW LEVEL SECURITY;
CREATE POLICY receipt_read ON recruitment_interview_receipts FOR SELECT USING(EXISTS(SELECT 1 FROM recruitment_interviews i WHERE i.tenant_id=recruitment_interview_receipts.tenant_id AND i.id=interview_id));
CREATE POLICY receipt_insert ON recruitment_interview_receipts FOR INSERT WITH CHECK(has_permission(tenant_id,'recruitment.interview.evaluate') AND membership_id IN(SELECT id FROM tenant_memberships WHERE tenant_id=recruitment_interview_receipts.tenant_id) AND EXISTS(SELECT 1 FROM recruitment_interviews i WHERE i.tenant_id=recruitment_interview_receipts.tenant_id AND i.id=interview_id AND i.status='HELD'));
GRANT SELECT,INSERT ON recruitment_interview_receipts TO hrerp_app;
ALTER TABLE recruitment_interview_events ENABLE ROW LEVEL SECURITY;ALTER TABLE recruitment_interview_events FORCE ROW LEVEL SECURITY;
CREATE POLICY interview_event_read ON recruitment_interview_events FOR SELECT USING(EXISTS(SELECT 1 FROM recruitment_interviews i WHERE i.tenant_id=recruitment_interview_events.tenant_id AND i.id=interview_id));
CREATE POLICY interview_event_insert ON recruitment_interview_events FOR INSERT WITH CHECK(authenticated_tenant(tenant_id) AND (has_permission(tenant_id,'recruitment.interview.schedule') OR has_permission(tenant_id,'recruitment.interview.evaluate')) AND EXISTS(SELECT 1 FROM recruitment_interviews i WHERE i.tenant_id=recruitment_interview_events.tenant_id AND i.id=interview_id));
GRANT SELECT,INSERT ON recruitment_interview_events TO hrerp_app;
CREATE POLICY interview_evaluator_notice ON notifications FOR INSERT WITH CHECK(authenticated_tenant(tenant_id) AND has_permission(tenant_id,'recruitment.interview.evaluate'));

-- The private availability function sees conflicts across scoped branches, returns only a boolean,
-- and verifies the original issuer/subject's actual membership/permission/scope explicitly.
CREATE POLICY interview_conflict_directory ON recruitment_interviews FOR SELECT TO hrerp_migrator USING(tenant_id=nullif(current_setting('app.tenant_id',true),'')::uuid);
CREATE POLICY panel_conflict_directory ON recruitment_interview_panel FOR SELECT TO hrerp_migrator USING(tenant_id=nullif(current_setting('app.tenant_id',true),'')::uuid);
CREATE POLICY application_conflict_directory ON candidate_applications FOR SELECT TO hrerp_migrator USING(tenant_id=nullif(current_setting('app.tenant_id',true),'')::uuid);
CREATE POLICY job_conflict_directory ON job_openings FOR SELECT TO hrerp_migrator USING(tenant_id=nullif(current_setting('app.tenant_id',true),'')::uuid);
CREATE POLICY candidate_conflict_directory ON candidates FOR SELECT TO hrerp_migrator USING(tenant_id=nullif(current_setting('app.tenant_id',true),'')::uuid);
CREATE FUNCTION recruitment_interview_available(selected_tenant uuid,selected_application uuid,excluded_interview uuid,new_start timestamptz,new_end timestamptz,new_panel uuid[]) RETURNS boolean
LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path=pg_catalog,public AS $$
DECLARE selected_branch uuid;selected_entity uuid;selected_candidate uuid;
BEGIN
 IF selected_tenant IS DISTINCT FROM nullif(current_setting('app.tenant_id',true),'')::uuid THEN RAISE insufficient_privilege; END IF;
 SELECT j.branch_id,j.legal_entity_id,coalesce(c.merged_into_id,c.id) INTO selected_branch,selected_entity,selected_candidate FROM public.candidate_applications a JOIN public.job_openings j ON j.tenant_id=a.tenant_id AND j.id=a.job_id JOIN public.candidates c ON c.tenant_id=a.tenant_id AND c.id=a.candidate_id WHERE a.tenant_id=selected_tenant AND a.id=selected_application;
 IF selected_candidate IS NULL OR NOT EXISTS(
  SELECT 1 FROM public.tenant_memberships m JOIN public.user_accounts u ON u.id=m.user_id JOIN public.tenants t ON t.id=m.tenant_id
  JOIN public.user_role_assignments a ON a.tenant_id=m.tenant_id AND a.membership_id=m.id JOIN public.roles r ON r.tenant_id=a.tenant_id AND r.id=a.role_id JOIN public.role_permissions p ON p.tenant_id=r.tenant_id AND p.role_id=r.id
  WHERE m.tenant_id=selected_tenant AND m.status='ACTIVE' AND u.status='ACTIVE' AND r.status='ACTIVE' AND t.status IN('ACTIVE','TRIAL')
   AND u.issuer=current_setting('app.issuer',true) AND u.subject=current_setting('app.subject',true) AND p.permission_code='recruitment.interview.schedule'
   AND (m.access_scope='TENANT' OR (m.access_scope='ASSIGNED_BRANCHES' AND EXISTS(SELECT 1 FROM public.user_access_scopes s WHERE s.tenant_id=m.tenant_id AND s.membership_id=m.id AND s.branch_id=selected_branch)) OR (m.access_scope='LEGAL_ENTITY' AND EXISTS(SELECT 1 FROM public.user_access_scopes s WHERE s.tenant_id=m.tenant_id AND s.membership_id=m.id AND s.legal_entity_id=selected_entity)))
 ) THEN RAISE insufficient_privilege USING MESSAGE='Interview availability access denied'; END IF;
 IF new_start IS NULL OR new_end IS NULL OR new_end<=new_start OR new_panel IS NULL OR cardinality(new_panel) NOT BETWEEN 1 AND 10 THEN RAISE invalid_parameter_value; END IF;
 IF excluded_interview IS NOT NULL AND NOT EXISTS(SELECT 1 FROM public.recruitment_interviews i WHERE i.tenant_id=selected_tenant AND i.id=excluded_interview AND i.application_id=selected_application) THEN RAISE insufficient_privilege; END IF;
 RETURN NOT EXISTS(SELECT 1 FROM public.recruitment_interviews i JOIN public.candidates c ON c.tenant_id=i.tenant_id AND c.id=i.candidate_id WHERE i.tenant_id=selected_tenant AND i.id IS DISTINCT FROM excluded_interview AND i.status IN('SCHEDULED','HELD') AND i.start_at<new_end AND i.end_at>new_start AND (coalesce(c.merged_into_id,c.id)=selected_candidate OR EXISTS(SELECT 1 FROM public.recruitment_interview_panel p WHERE p.tenant_id=i.tenant_id AND p.interview_id=i.id AND p.membership_id=ANY(new_panel))));
END $$;
REVOKE ALL ON FUNCTION recruitment_interview_available(uuid,uuid,uuid,timestamptz,timestamptz,uuid[]) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION recruitment_interview_available(uuid,uuid,uuid,timestamptz,timestamptz,uuid[]) TO hrerp_app;
