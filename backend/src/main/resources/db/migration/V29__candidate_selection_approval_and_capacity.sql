INSERT INTO permissions(code,module) VALUES('recruitment.selection.view','recruitment');
ALTER TABLE job_openings ADD COLUMN reserved_positions integer NOT NULL DEFAULT 0 CHECK(reserved_positions>=0);
ALTER TABLE job_openings ADD CHECK(filled_positions+reserved_positions<=positions);
CREATE TABLE candidate_selections(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,request_key uuid NOT NULL,creation_fingerprint varchar(64) NOT NULL,
 application_id uuid NOT NULL,candidate_id uuid NOT NULL,candidate_name varchar(250) NOT NULL,candidate_code varchar(40) NOT NULL,job_id uuid NOT NULL,job_title varchar(200) NOT NULL,
 legal_entity_id uuid NOT NULL,branch_id uuid NOT NULL,proposed_designation_id uuid NOT NULL,proposed_joining_date date NOT NULL,target_stage varchar(40) NOT NULL,
 route_version_id uuid NOT NULL,reason varchar(1000) NOT NULL,status varchar(20) NOT NULL CHECK(status IN('DRAFT','PENDING_APPROVAL','APPROVED','REJECTED','WITHDRAWN')),
 version bigint NOT NULL DEFAULT 0,application_version bigint NOT NULL,offer_started boolean NOT NULL DEFAULT false,
 created_by uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),UNIQUE(tenant_id,id),UNIQUE(tenant_id,request_key),
 FOREIGN KEY(tenant_id,application_id) REFERENCES candidate_applications(tenant_id,id),FOREIGN KEY(tenant_id,candidate_id) REFERENCES candidates(tenant_id,id),FOREIGN KEY(tenant_id,job_id) REFERENCES job_openings(tenant_id,id),
 FOREIGN KEY(tenant_id,legal_entity_id) REFERENCES legal_entities(tenant_id,id),FOREIGN KEY(tenant_id,branch_id) REFERENCES branches(tenant_id,id),FOREIGN KEY(tenant_id,proposed_designation_id) REFERENCES designations(tenant_id,id),
 FOREIGN KEY(tenant_id,route_version_id) REFERENCES workflow_route_versions(tenant_id,id),FOREIGN KEY(tenant_id,created_by) REFERENCES tenant_memberships(tenant_id,user_id)
);
CREATE UNIQUE INDEX one_active_selection_per_application ON candidate_selections(tenant_id,application_id) WHERE status IN('DRAFT','PENDING_APPROVAL','APPROVED');
CREATE TABLE candidate_selection_compensation(
 tenant_id uuid NOT NULL,selection_id uuid NOT NULL,monthly_amount numeric(18,2) NOT NULL CHECK(monthly_amount>=0),currency varchar(3) NOT NULL,
 PRIMARY KEY(tenant_id,selection_id),FOREIGN KEY(tenant_id,selection_id) REFERENCES candidate_selections(tenant_id,id)
);
CREATE TABLE candidate_selection_compensation_events(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,selection_id uuid NOT NULL,previous_value jsonb,next_value jsonb NOT NULL,actor_id uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),
 FOREIGN KEY(tenant_id,selection_id) REFERENCES candidate_selections(tenant_id,id),FOREIGN KEY(tenant_id,actor_id) REFERENCES tenant_memberships(tenant_id,user_id)
);
ALTER TABLE candidate_selections ENABLE ROW LEVEL SECURITY;ALTER TABLE candidate_selections FORCE ROW LEVEL SECURITY;
CREATE POLICY selection_read ON candidate_selections FOR SELECT USING(time_scope(tenant_id,branch_id,legal_entity_id) AND has_permission(tenant_id,'recruitment.candidate.view') AND (has_permission(tenant_id,'recruitment.selection.view') OR has_permission(tenant_id,'recruitment.selection.manage') OR has_permission(tenant_id,'recruitment.selection.approve')));
CREATE POLICY selection_insert ON candidate_selections FOR INSERT WITH CHECK(time_scope(tenant_id,branch_id,legal_entity_id) AND has_permission(tenant_id,'recruitment.selection.manage') AND status='DRAFT');
CREATE POLICY selection_update ON candidate_selections FOR UPDATE USING(time_scope(tenant_id,branch_id,legal_entity_id) AND (has_permission(tenant_id,'recruitment.selection.manage') OR has_permission(tenant_id,'recruitment.selection.approve') OR has_permission(tenant_id,'recruitment.offer.create') OR has_permission(tenant_id,'recruitment.convert'))) WITH CHECK(authenticated_tenant(tenant_id));
GRANT SELECT,INSERT,UPDATE ON candidate_selections TO hrerp_app;
ALTER TABLE candidate_selection_compensation ENABLE ROW LEVEL SECURITY;ALTER TABLE candidate_selection_compensation FORCE ROW LEVEL SECURITY;
CREATE POLICY selection_compensation_read ON candidate_selection_compensation FOR SELECT USING(has_permission(tenant_id,'recruitment.compensation.view') AND EXISTS(SELECT 1 FROM candidate_selections s WHERE s.tenant_id=candidate_selection_compensation.tenant_id AND s.id=selection_id));
CREATE POLICY selection_compensation_insert ON candidate_selection_compensation FOR INSERT WITH CHECK(has_permission(tenant_id,'recruitment.compensation.manage') AND EXISTS(SELECT 1 FROM candidate_selections s WHERE s.tenant_id=candidate_selection_compensation.tenant_id AND s.id=selection_id AND s.status='DRAFT'));
CREATE POLICY selection_compensation_update ON candidate_selection_compensation FOR UPDATE USING(has_permission(tenant_id,'recruitment.compensation.manage') AND EXISTS(SELECT 1 FROM candidate_selections s WHERE s.tenant_id=candidate_selection_compensation.tenant_id AND s.id=selection_id AND s.status='DRAFT')) WITH CHECK(authenticated_tenant(tenant_id));
GRANT SELECT,INSERT,UPDATE ON candidate_selection_compensation TO hrerp_app;
ALTER TABLE candidate_selection_compensation_events ENABLE ROW LEVEL SECURITY;ALTER TABLE candidate_selection_compensation_events FORCE ROW LEVEL SECURITY;
CREATE POLICY selection_compensation_event_read ON candidate_selection_compensation_events FOR SELECT USING(has_permission(tenant_id,'recruitment.compensation.view') AND EXISTS(SELECT 1 FROM candidate_selections s WHERE s.tenant_id=candidate_selection_compensation_events.tenant_id AND s.id=selection_id));
CREATE POLICY selection_compensation_event_insert ON candidate_selection_compensation_events FOR INSERT WITH CHECK(has_permission(tenant_id,'recruitment.compensation.manage') AND EXISTS(SELECT 1 FROM candidate_selections s WHERE s.tenant_id=candidate_selection_compensation_events.tenant_id AND s.id=selection_id AND s.status='DRAFT'));
GRANT SELECT,INSERT ON candidate_selection_compensation_events TO hrerp_app;
ALTER TABLE recruitment_events DROP CONSTRAINT recruitment_events_resource_kind_check;
ALTER TABLE recruitment_events ADD CHECK(resource_kind IN('REQUISITION','JOB','CONFIGURATION','SELECTION'));
CREATE POLICY selection_event_read ON recruitment_events FOR SELECT USING(resource_kind='SELECTION' AND time_scope(tenant_id,branch_id,legal_entity_id) AND has_permission(tenant_id,'recruitment.selection.view'));
CREATE POLICY selection_capacity_update ON job_openings FOR UPDATE USING(time_scope(tenant_id,branch_id,legal_entity_id) AND has_permission(tenant_id,'recruitment.selection.approve')) WITH CHECK(authenticated_tenant(tenant_id));
CREATE POLICY selection_application_update ON candidate_applications FOR UPDATE USING(has_permission(tenant_id,'recruitment.selection.approve') AND EXISTS(SELECT 1 FROM job_openings j WHERE j.tenant_id=candidate_applications.tenant_id AND j.id=job_id)) WITH CHECK(authenticated_tenant(tenant_id));
CREATE POLICY selection_notification ON notifications FOR INSERT WITH CHECK(authenticated_tenant(tenant_id) AND (has_permission(tenant_id,'recruitment.selection.manage') OR has_permission(tenant_id,'recruitment.selection.approve')));
CREATE POLICY selection_requester_withdraw ON workflow_instances FOR UPDATE USING(authenticated_tenant(tenant_id) AND domain='RECRUITMENT_SELECTION' AND status='PENDING' AND has_permission(tenant_id,'recruitment.selection.manage') AND requester_id IN(SELECT id FROM tenant_memberships WHERE tenant_id=workflow_instances.tenant_id)) WITH CHECK(authenticated_tenant(tenant_id) AND status='CANCELLED');
