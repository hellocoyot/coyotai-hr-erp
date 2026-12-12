CREATE TABLE candidates(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,request_key uuid NOT NULL,creation_fingerprint varchar(64) NOT NULL,code varchar(40) NOT NULL,
 legal_entity_id uuid NOT NULL,branch_id uuid NOT NULL,first_name varchar(100) NOT NULL,last_name varchar(100) NOT NULL,email varchar(254) NOT NULL,normalized_email varchar(254) NOT NULL,
 phone varchar(30),normalized_phone varchar(30),current_location varchar(200) NOT NULL,preferred_location varchar(200) NOT NULL,current_company varchar(200) NOT NULL,
 current_designation varchar(200) NOT NULL,experience_months integer NOT NULL CHECK(experience_months BETWEEN 0 AND 1200),relevant_experience_months integer NOT NULL CHECK(relevant_experience_months BETWEEN 0 AND experience_months),
 qualification varchar(200) NOT NULL,skills varchar(2000) NOT NULL,notice_days integer NOT NULL CHECK(notice_days BETWEEN 0 AND 730),available_joining_date date NOT NULL,
 status varchar(10) NOT NULL DEFAULT 'ACTIVE' CHECK(status IN('ACTIVE','ARCHIVED')),version bigint NOT NULL DEFAULT 0,created_by uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(tenant_id,id),UNIQUE(tenant_id,code),UNIQUE(tenant_id,normalized_email),UNIQUE(tenant_id,request_key),
 FOREIGN KEY(tenant_id,legal_entity_id) REFERENCES legal_entities(tenant_id,id),FOREIGN KEY(tenant_id,branch_id) REFERENCES branches(tenant_id,id),FOREIGN KEY(tenant_id,created_by) REFERENCES tenant_memberships(tenant_id,user_id)
);
CREATE UNIQUE INDEX candidate_phone_idx ON candidates(tenant_id,normalized_phone) WHERE normalized_phone IS NOT NULL;
CREATE TABLE candidate_compensation(
 tenant_id uuid NOT NULL,candidate_id uuid NOT NULL,expected_amount numeric(18,2) NOT NULL CHECK(expected_amount>=0),currency varchar(3) NOT NULL,
 PRIMARY KEY(tenant_id,candidate_id),FOREIGN KEY(tenant_id,candidate_id) REFERENCES candidates(tenant_id,id)
);
CREATE TABLE candidate_applications(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,request_key uuid NOT NULL,candidate_id uuid NOT NULL,job_id uuid NOT NULL,source_version_id uuid NOT NULL,
 pipeline_version_id uuid NOT NULL,stage_code varchar(40) NOT NULL,stage_kind varchar(30) NOT NULL,remarks varchar(2000) NOT NULL,
 employee_id uuid,version bigint NOT NULL DEFAULT 0,created_by uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(tenant_id,id),UNIQUE(tenant_id,candidate_id,job_id),UNIQUE(tenant_id,request_key),
 FOREIGN KEY(tenant_id,candidate_id) REFERENCES candidates(tenant_id,id),FOREIGN KEY(tenant_id,job_id) REFERENCES job_openings(tenant_id,id),
 FOREIGN KEY(tenant_id,source_version_id) REFERENCES recruitment_definition_versions(tenant_id,id),FOREIGN KEY(tenant_id,pipeline_version_id) REFERENCES recruitment_definition_versions(tenant_id,id),
 FOREIGN KEY(tenant_id,employee_id) REFERENCES employees(tenant_id,id),FOREIGN KEY(tenant_id,created_by) REFERENCES tenant_memberships(tenant_id,user_id)
);
CREATE TABLE candidate_events(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,candidate_id uuid NOT NULL,application_id uuid,action varchar(40) NOT NULL,reason varchar(2000) NOT NULL,
 previous_value jsonb,next_value jsonb NOT NULL,actor_id uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),
 FOREIGN KEY(tenant_id,candidate_id) REFERENCES candidates(tenant_id,id),FOREIGN KEY(tenant_id,application_id) REFERENCES candidate_applications(tenant_id,id),FOREIGN KEY(tenant_id,actor_id) REFERENCES tenant_memberships(tenant_id,user_id)
);
CREATE TABLE candidate_compensation_events(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,candidate_id uuid NOT NULL,previous_value jsonb,next_value jsonb NOT NULL,actor_id uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),
 FOREIGN KEY(tenant_id,candidate_id) REFERENCES candidates(tenant_id,id),FOREIGN KEY(tenant_id,actor_id) REFERENCES tenant_memberships(tenant_id,user_id)
);
CREATE INDEX application_pipeline_idx ON candidate_applications(tenant_id,job_id,stage_code,created_at);
ALTER TABLE candidate_applications ENABLE ROW LEVEL SECURITY;ALTER TABLE candidate_applications FORCE ROW LEVEL SECURITY;
CREATE POLICY application_read ON candidate_applications FOR SELECT USING(has_permission(tenant_id,'recruitment.candidate.view') AND EXISTS(SELECT 1 FROM job_openings j WHERE j.tenant_id=candidate_applications.tenant_id AND j.id=job_id));
CREATE POLICY application_insert ON candidate_applications FOR INSERT WITH CHECK(has_permission(tenant_id,'recruitment.candidate.manage') AND employee_id IS NULL AND EXISTS(SELECT 1 FROM job_openings j WHERE j.tenant_id=candidate_applications.tenant_id AND j.id=job_id AND j.status='OPEN'));
CREATE POLICY application_update ON candidate_applications FOR UPDATE USING(has_permission(tenant_id,'recruitment.candidate.manage') AND EXISTS(SELECT 1 FROM job_openings j WHERE j.tenant_id=candidate_applications.tenant_id AND j.id=job_id)) WITH CHECK(authenticated_tenant(tenant_id));
GRANT SELECT,INSERT,UPDATE(stage_code,stage_kind,version) ON candidate_applications TO hrerp_app;
ALTER TABLE candidates ENABLE ROW LEVEL SECURITY;ALTER TABLE candidates FORCE ROW LEVEL SECURITY;
CREATE POLICY candidate_read ON candidates FOR SELECT USING(has_permission(tenant_id,'recruitment.candidate.view') AND (time_scope(tenant_id,branch_id,legal_entity_id) OR EXISTS(SELECT 1 FROM candidate_applications a WHERE a.tenant_id=candidates.tenant_id AND a.candidate_id=candidates.id)));
CREATE POLICY candidate_insert ON candidates FOR INSERT WITH CHECK(has_permission(tenant_id,'recruitment.candidate.manage') AND time_scope(tenant_id,branch_id,legal_entity_id));
CREATE POLICY candidate_update ON candidates FOR UPDATE USING(has_permission(tenant_id,'recruitment.candidate.manage') AND time_scope(tenant_id,branch_id,legal_entity_id)) WITH CHECK(authenticated_tenant(tenant_id));
GRANT SELECT,INSERT ON candidates TO hrerp_app;
GRANT UPDATE(first_name,last_name,email,normalized_email,phone,normalized_phone,current_location,preferred_location,current_company,current_designation,experience_months,relevant_experience_months,qualification,skills,notice_days,available_joining_date,status,version) ON candidates TO hrerp_app;
ALTER TABLE candidate_compensation ENABLE ROW LEVEL SECURITY;ALTER TABLE candidate_compensation FORCE ROW LEVEL SECURITY;
CREATE POLICY candidate_financial_read ON candidate_compensation FOR SELECT USING(has_permission(tenant_id,'recruitment.compensation.view') AND EXISTS(SELECT 1 FROM candidates c WHERE c.tenant_id=candidate_compensation.tenant_id AND c.id=candidate_id));
CREATE POLICY candidate_financial_insert ON candidate_compensation FOR INSERT WITH CHECK(has_permission(tenant_id,'recruitment.compensation.manage') AND EXISTS(SELECT 1 FROM candidates c WHERE c.tenant_id=candidate_compensation.tenant_id AND c.id=candidate_id));
CREATE POLICY candidate_financial_update ON candidate_compensation FOR UPDATE USING(has_permission(tenant_id,'recruitment.compensation.manage') AND EXISTS(SELECT 1 FROM candidates c WHERE c.tenant_id=candidate_compensation.tenant_id AND c.id=candidate_id)) WITH CHECK(authenticated_tenant(tenant_id));
GRANT SELECT,INSERT,UPDATE ON candidate_compensation TO hrerp_app;
ALTER TABLE candidate_compensation_events ENABLE ROW LEVEL SECURITY;ALTER TABLE candidate_compensation_events FORCE ROW LEVEL SECURITY;
CREATE POLICY candidate_financial_event_read ON candidate_compensation_events FOR SELECT USING(has_permission(tenant_id,'recruitment.compensation.view') AND EXISTS(SELECT 1 FROM candidates c WHERE c.tenant_id=candidate_compensation_events.tenant_id AND c.id=candidate_id));
CREATE POLICY candidate_financial_event_insert ON candidate_compensation_events FOR INSERT WITH CHECK(has_permission(tenant_id,'recruitment.compensation.manage') AND EXISTS(SELECT 1 FROM candidates c WHERE c.tenant_id=candidate_compensation_events.tenant_id AND c.id=candidate_id));
GRANT SELECT,INSERT ON candidate_compensation_events TO hrerp_app;
ALTER TABLE candidate_events ENABLE ROW LEVEL SECURITY;ALTER TABLE candidate_events FORCE ROW LEVEL SECURITY;
CREATE POLICY candidate_event_read ON candidate_events FOR SELECT USING(EXISTS(SELECT 1 FROM candidates c WHERE c.tenant_id=candidate_events.tenant_id AND c.id=candidate_id) AND (application_id IS NULL OR EXISTS(SELECT 1 FROM candidate_applications a WHERE a.tenant_id=candidate_events.tenant_id AND a.id=application_id)));
CREATE POLICY candidate_event_insert ON candidate_events FOR INSERT WITH CHECK(authenticated_tenant(tenant_id) AND has_permission(tenant_id,'recruitment.candidate.manage') AND EXISTS(SELECT 1 FROM candidates c WHERE c.tenant_id=candidate_events.tenant_id AND c.id=candidate_id));
GRANT SELECT,INSERT ON candidate_events TO hrerp_app;
