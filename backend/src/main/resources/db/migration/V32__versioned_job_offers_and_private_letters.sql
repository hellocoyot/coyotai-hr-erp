INSERT INTO permissions(code,module) VALUES('recruitment.offer.view','recruitment'),('recruitment.offer.update','recruitment'),('recruitment.offer.submit','recruitment'),('recruitment.offer.record_response','recruitment');
-- Preserve the original restrictive definition boundary, adding only applicable entity definitions for authorized branch offer authors.
DROP POLICY payroll_definition_scope ON payroll_definitions;
CREATE POLICY payroll_definition_scope ON payroll_definitions AS RESTRICTIVE FOR SELECT USING(legal_entity_id IS NULL OR time_scope(tenant_id,NULL,legal_entity_id) OR (has_permission(tenant_id,'payroll.configuration.view') AND has_permission(tenant_id,'recruitment.offer.view') AND has_permission(tenant_id,'recruitment.compensation.view') AND EXISTS(SELECT 1 FROM branches b WHERE b.tenant_id=payroll_definitions.tenant_id AND b.legal_entity_id=payroll_definitions.legal_entity_id AND time_scope(b.tenant_id,b.id,b.legal_entity_id))));
-- Branch offer authors may use applicable published payroll definitions, without employee salary access.
CREATE POLICY offer_payroll_definition_read ON payroll_definitions FOR SELECT USING(authenticated_tenant(tenant_id) AND has_permission(tenant_id,'payroll.configuration.view') AND has_permission(tenant_id,'recruitment.offer.view') AND has_permission(tenant_id,'recruitment.compensation.view') AND (kind='COMPONENT' OR EXISTS(SELECT 1 FROM branches b WHERE b.tenant_id=payroll_definitions.tenant_id AND b.legal_entity_id=payroll_definitions.legal_entity_id AND time_scope(b.tenant_id,b.id,b.legal_entity_id))));
CREATE TABLE job_offers(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,selection_id uuid NOT NULL,application_id uuid NOT NULL,candidate_id uuid NOT NULL,job_id uuid NOT NULL,
 code varchar(40) NOT NULL,candidate_name varchar(250) NOT NULL,job_title varchar(200) NOT NULL,legal_entity_id uuid NOT NULL,branch_id uuid NOT NULL,
 latest_version integer NOT NULL DEFAULT 1 CHECK(latest_version>0),capacity_resolved boolean NOT NULL DEFAULT false,
 created_by uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(tenant_id,id),UNIQUE(tenant_id,selection_id),UNIQUE(tenant_id,code),
 FOREIGN KEY(tenant_id,selection_id) REFERENCES candidate_selections(tenant_id,id),FOREIGN KEY(tenant_id,application_id) REFERENCES candidate_applications(tenant_id,id),
 FOREIGN KEY(tenant_id,candidate_id) REFERENCES candidates(tenant_id,id),FOREIGN KEY(tenant_id,job_id) REFERENCES job_openings(tenant_id,id),
 FOREIGN KEY(tenant_id,branch_id,legal_entity_id) REFERENCES branches(tenant_id,id,legal_entity_id),FOREIGN KEY(tenant_id,created_by) REFERENCES tenant_memberships(tenant_id,user_id)
);
CREATE TABLE job_offer_versions(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,offer_id uuid NOT NULL,version integer NOT NULL CHECK(version>0),row_version bigint NOT NULL DEFAULT 0,
 request_key uuid NOT NULL,creation_fingerprint varchar(64) NOT NULL,
 status varchar(20) NOT NULL DEFAULT 'DRAFT' CHECK(status IN('DRAFT','PENDING_APPROVAL','APPROVED','REJECTED','RELEASED','ACCEPTED','DECLINED','EXPIRED','WITHDRAWN','SUPERSEDED')),
 joining_date date NOT NULL,issue_date date NOT NULL,expiry_date date NOT NULL,template_version_id uuid NOT NULL,route_version_id uuid NOT NULL,
 employment_terms jsonb NOT NULL,document_id uuid,delivery_status varchar(30) NOT NULL DEFAULT 'NOT_RELEASED' CHECK(delivery_status IN('NOT_RELEASED','READY_TO_RELEASE','RELEASED','DELIVERY_PENDING','DELIVERY_CONFIRMED','DELIVERY_FAILED','DELIVERY_UNCERTAIN')),
 released_at timestamptz,response_at timestamptz,created_by uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),
 CHECK(expiry_date>=issue_date AND joining_date>=issue_date),UNIQUE(tenant_id,id),UNIQUE(tenant_id,offer_id,version),UNIQUE(tenant_id,request_key),
 FOREIGN KEY(tenant_id,offer_id) REFERENCES job_offers(tenant_id,id),FOREIGN KEY(tenant_id,template_version_id) REFERENCES hr_letter_template_versions(tenant_id,id),
 FOREIGN KEY(tenant_id,route_version_id) REFERENCES workflow_route_versions(tenant_id,id),FOREIGN KEY(tenant_id,created_by) REFERENCES tenant_memberships(tenant_id,user_id),
 FOREIGN KEY(tenant_id,document_id) REFERENCES private_generated_documents(tenant_id,id)
);
CREATE UNIQUE INDEX offer_one_active_version ON job_offer_versions(tenant_id,offer_id) WHERE status IN('DRAFT','PENDING_APPROVAL','APPROVED','RELEASED','ACCEPTED');
CREATE INDEX offer_list_filter ON job_offer_versions(tenant_id,status,joining_date);
CREATE TABLE job_offer_private_terms(
 tenant_id uuid NOT NULL,version_id uuid NOT NULL,payload jsonb NOT NULL,PRIMARY KEY(tenant_id,version_id),
 FOREIGN KEY(tenant_id,version_id) REFERENCES job_offer_versions(tenant_id,id)
);
CREATE TABLE job_offer_events(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,offer_id uuid NOT NULL,version_id uuid NOT NULL,action varchar(30) NOT NULL,
 previous_status varchar(20),next_status varchar(20) NOT NULL,reason varchar(1000) NOT NULL,actor_id uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),
 FOREIGN KEY(tenant_id,offer_id) REFERENCES job_offers(tenant_id,id),FOREIGN KEY(tenant_id,version_id) REFERENCES job_offer_versions(tenant_id,id),
 FOREIGN KEY(tenant_id,actor_id) REFERENCES tenant_memberships(tenant_id,user_id)
);
CREATE TABLE job_offer_private_events(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,version_id uuid NOT NULL,previous_value jsonb,next_value jsonb NOT NULL,actor_id uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),
 FOREIGN KEY(tenant_id,version_id) REFERENCES job_offer_versions(tenant_id,id),FOREIGN KEY(tenant_id,actor_id) REFERENCES tenant_memberships(tenant_id,user_id)
);
CREATE TABLE job_offer_releases(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,version_id uuid NOT NULL,request_key uuid NOT NULL,creation_fingerprint varchar(64) NOT NULL,
 channel varchar(30) NOT NULL CHECK(channel IN('PDF_DOWNLOAD','MANUAL_DELIVERY','EMAIL')),evidence varchar(1000) NOT NULL,actor_id uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(tenant_id,version_id),UNIQUE(tenant_id,request_key),FOREIGN KEY(tenant_id,version_id) REFERENCES job_offer_versions(tenant_id,id),
 FOREIGN KEY(tenant_id,actor_id) REFERENCES tenant_memberships(tenant_id,user_id)
);
CREATE TABLE job_offer_responses(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,version_id uuid NOT NULL,request_key uuid NOT NULL,creation_fingerprint varchar(64) NOT NULL,
 response varchar(15) NOT NULL CHECK(response IN('ACCEPTED','DECLINED')),response_date date NOT NULL,source varchar(100) NOT NULL,evidence varchar(1000) NOT NULL,remarks varchar(1000) NOT NULL,
 actor_id uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),UNIQUE(tenant_id,version_id),UNIQUE(tenant_id,request_key),
 FOREIGN KEY(tenant_id,version_id) REFERENCES job_offer_versions(tenant_id,id),FOREIGN KEY(tenant_id,actor_id) REFERENCES tenant_memberships(tenant_id,user_id)
);

ALTER TABLE job_offers ENABLE ROW LEVEL SECURITY;ALTER TABLE job_offers FORCE ROW LEVEL SECURITY;
CREATE POLICY offer_read ON job_offers FOR SELECT USING(time_scope(tenant_id,branch_id,legal_entity_id) AND has_permission(tenant_id,'recruitment.offer.view') AND has_permission(tenant_id,'recruitment.candidate.view'));
CREATE POLICY offer_insert ON job_offers FOR INSERT WITH CHECK(time_scope(tenant_id,branch_id,legal_entity_id) AND has_permission(tenant_id,'recruitment.offer.create'));
CREATE POLICY offer_update ON job_offers FOR UPDATE USING(time_scope(tenant_id,branch_id,legal_entity_id) AND (has_permission(tenant_id,'recruitment.offer.update') OR has_permission(tenant_id,'recruitment.offer.release') OR has_permission(tenant_id,'recruitment.offer.record_response') OR has_permission(tenant_id,'recruitment.convert'))) WITH CHECK(authenticated_tenant(tenant_id));
GRANT SELECT,INSERT,UPDATE(latest_version,capacity_resolved) ON job_offers TO hrerp_app;
ALTER TABLE job_offer_versions ENABLE ROW LEVEL SECURITY;ALTER TABLE job_offer_versions FORCE ROW LEVEL SECURITY;
CREATE POLICY offer_version_read ON job_offer_versions FOR SELECT USING(EXISTS(SELECT 1 FROM job_offers o WHERE o.tenant_id=job_offer_versions.tenant_id AND o.id=offer_id));
CREATE POLICY offer_version_insert ON job_offer_versions FOR INSERT WITH CHECK(status='DRAFT' AND (has_permission(tenant_id,'recruitment.offer.create') OR has_permission(tenant_id,'recruitment.offer.update')) AND EXISTS(SELECT 1 FROM job_offers o WHERE o.tenant_id=job_offer_versions.tenant_id AND o.id=offer_id));
CREATE POLICY offer_version_update ON job_offer_versions FOR UPDATE USING(EXISTS(SELECT 1 FROM job_offers o WHERE o.tenant_id=job_offer_versions.tenant_id AND o.id=offer_id) AND (has_permission(tenant_id,'recruitment.offer.update') OR has_permission(tenant_id,'recruitment.offer.submit') OR has_permission(tenant_id,'recruitment.offer.approve') OR has_permission(tenant_id,'recruitment.offer.release') OR has_permission(tenant_id,'recruitment.offer.record_response') OR has_permission(tenant_id,'recruitment.convert'))) WITH CHECK(authenticated_tenant(tenant_id));
GRANT SELECT,INSERT,UPDATE(joining_date,issue_date,expiry_date,template_version_id,route_version_id,employment_terms,status,row_version,document_id,delivery_status,released_at,response_at) ON job_offer_versions TO hrerp_app;
CREATE FUNCTION preserve_issued_job_offer() RETURNS trigger LANGUAGE plpgsql SET search_path=public,pg_temp AS $$
BEGIN
 IF NOT (CASE OLD.status
  WHEN 'DRAFT' THEN NEW.status IN('DRAFT','PENDING_APPROVAL','WITHDRAWN')
  WHEN 'PENDING_APPROVAL' THEN NEW.status IN('APPROVED','REJECTED','WITHDRAWN','SUPERSEDED')
  WHEN 'APPROVED' THEN NEW.status IN('APPROVED','RELEASED','WITHDRAWN','EXPIRED','SUPERSEDED')
  WHEN 'REJECTED' THEN NEW.status IN('WITHDRAWN','SUPERSEDED')
  WHEN 'RELEASED' THEN NEW.status IN('RELEASED','ACCEPTED','DECLINED','EXPIRED','WITHDRAWN','SUPERSEDED')
  WHEN 'ACCEPTED' THEN NEW.status IN('WITHDRAWN','SUPERSEDED') ELSE false END) THEN RAISE EXCEPTION 'Invalid immutable offer state transition'; END IF;
 IF NOT (CASE NEW.status
  WHEN 'DRAFT' THEN has_permission(NEW.tenant_id,'recruitment.offer.update')
  WHEN 'PENDING_APPROVAL' THEN has_permission(NEW.tenant_id,'recruitment.offer.submit')
  WHEN 'APPROVED' THEN CASE WHEN OLD.status='APPROVED' THEN has_permission(NEW.tenant_id,'hr.letter.generate') AND has_permission(NEW.tenant_id,'recruitment.offer.release') ELSE has_permission(NEW.tenant_id,'recruitment.offer.approve') END
  WHEN 'REJECTED' THEN has_permission(NEW.tenant_id,'recruitment.offer.approve')
  WHEN 'RELEASED' THEN has_permission(NEW.tenant_id,'recruitment.offer.release')
  WHEN 'ACCEPTED' THEN has_permission(NEW.tenant_id,'recruitment.offer.record_response')
  WHEN 'DECLINED' THEN has_permission(NEW.tenant_id,'recruitment.offer.record_response')
  ELSE has_permission(NEW.tenant_id,'recruitment.offer.update') END) THEN RAISE EXCEPTION 'Offer transition requires its dedicated permission'; END IF;
 IF OLD.status IN('RELEASED','ACCEPTED') AND NEW.status IN('WITHDRAWN','SUPERSEDED') AND NOT has_permission(NEW.tenant_id,'recruitment.offer.release') THEN RAISE EXCEPTION 'Replacing a released offer requires release authority'; END IF;
 IF OLD.status<>'DRAFT' AND (NEW.joining_date<>OLD.joining_date OR NEW.issue_date<>OLD.issue_date OR NEW.expiry_date<>OLD.expiry_date OR NEW.template_version_id<>OLD.template_version_id OR NEW.route_version_id<>OLD.route_version_id OR NEW.employment_terms IS DISTINCT FROM OLD.employment_terms) THEN RAISE EXCEPTION 'Submitted and issued offer content is immutable; create a revision'; END IF;
 IF OLD.document_id IS NOT NULL AND NEW.document_id IS DISTINCT FROM OLD.document_id THEN RAISE EXCEPTION 'Issued offer documents cannot be overwritten'; END IF;
 IF NEW.document_id IS NOT NULL AND OLD.document_id IS NULL AND NOT EXISTS(SELECT 1 FROM generated_hr_letters l WHERE l.tenant_id=NEW.tenant_id AND l.source_id=NEW.id AND l.document_id=NEW.document_id AND l.template_version_id=NEW.template_version_id) THEN RAISE EXCEPTION 'Offer PDF must reference its own immutable issued copy'; END IF;
 IF NEW.row_version<>OLD.row_version+1 THEN RAISE EXCEPTION 'Invalid offer optimistic version'; END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER preserve_job_offer BEFORE UPDATE ON job_offer_versions FOR EACH ROW EXECUTE FUNCTION preserve_issued_job_offer();
ALTER TABLE job_offer_private_terms ENABLE ROW LEVEL SECURITY;ALTER TABLE job_offer_private_terms FORCE ROW LEVEL SECURITY;
CREATE POLICY offer_terms_read ON job_offer_private_terms FOR SELECT USING(has_permission(tenant_id,'recruitment.compensation.view') AND EXISTS(SELECT 1 FROM job_offer_versions v WHERE v.tenant_id=job_offer_private_terms.tenant_id AND v.id=version_id));
CREATE POLICY offer_terms_insert ON job_offer_private_terms FOR INSERT WITH CHECK(has_permission(tenant_id,'recruitment.compensation.manage') AND EXISTS(SELECT 1 FROM job_offer_versions v WHERE v.tenant_id=job_offer_private_terms.tenant_id AND v.id=version_id AND v.status='DRAFT'));
CREATE POLICY offer_terms_update ON job_offer_private_terms FOR UPDATE USING(has_permission(tenant_id,'recruitment.compensation.manage') AND has_permission(tenant_id,'recruitment.offer.update') AND EXISTS(SELECT 1 FROM job_offer_versions v WHERE v.tenant_id=job_offer_private_terms.tenant_id AND v.id=version_id AND v.status='DRAFT')) WITH CHECK(authenticated_tenant(tenant_id));
GRANT SELECT,INSERT,UPDATE(payload) ON job_offer_private_terms TO hrerp_app;
ALTER TABLE job_offer_private_events ENABLE ROW LEVEL SECURITY;ALTER TABLE job_offer_private_events FORCE ROW LEVEL SECURITY;
CREATE POLICY offer_private_event_read ON job_offer_private_events FOR SELECT USING(has_permission(tenant_id,'recruitment.compensation.view') AND EXISTS(SELECT 1 FROM job_offer_versions v WHERE v.tenant_id=job_offer_private_events.tenant_id AND v.id=version_id));
CREATE POLICY offer_private_event_insert ON job_offer_private_events FOR INSERT WITH CHECK(has_permission(tenant_id,'recruitment.compensation.manage') AND EXISTS(SELECT 1 FROM job_offer_versions v WHERE v.tenant_id=job_offer_private_events.tenant_id AND v.id=version_id AND v.status='DRAFT'));
GRANT SELECT,INSERT ON job_offer_private_events TO hrerp_app;
DO $$ DECLARE tab text; BEGIN
 FOREACH tab IN ARRAY ARRAY['job_offer_events','job_offer_releases','job_offer_responses'] LOOP
  EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY',tab);EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY',tab);
  EXECUTE format('CREATE POLICY offer_detail_read ON %I FOR SELECT USING(EXISTS(SELECT 1 FROM job_offer_versions v WHERE v.tenant_id=%I.tenant_id AND v.id=version_id) %s)',tab,tab,CASE WHEN tab='job_offer_events' THEN '' ELSE 'AND has_permission(tenant_id,''recruitment.compensation.view'')' END);
  EXECUTE format('CREATE POLICY offer_detail_insert ON %I FOR INSERT WITH CHECK(authenticated_tenant(tenant_id) AND EXISTS(SELECT 1 FROM job_offer_versions v WHERE v.tenant_id=%I.tenant_id AND v.id=version_id) AND (has_permission(tenant_id,''recruitment.offer.create'') OR has_permission(tenant_id,''recruitment.offer.update'') OR has_permission(tenant_id,''recruitment.offer.submit'') OR has_permission(tenant_id,''recruitment.offer.approve'') OR has_permission(tenant_id,''recruitment.offer.release'') OR has_permission(tenant_id,''recruitment.offer.record_response'')))',tab,tab);
  EXECUTE format('GRANT SELECT,INSERT ON %I TO hrerp_app',tab);
 END LOOP;
END $$;

ALTER TABLE private_generated_documents DROP CONSTRAINT private_generated_documents_check;
ALTER TABLE private_generated_documents ADD CONSTRAINT private_document_subject_purpose CHECK(
 (purpose='PAYSLIP' AND employee_id IS NOT NULL AND candidate_id IS NULL) OR
 (purpose IN('CANDIDATE_RESUME','CANDIDATE_ATTACHMENT') AND candidate_id IS NOT NULL AND employee_id IS NULL) OR
 (purpose='HR_LETTER' AND ((candidate_id IS NOT NULL AND employee_id IS NULL) OR (employee_id IS NOT NULL AND candidate_id IS NULL)))
);
CREATE TABLE generated_hr_letters(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,template_version_id uuid NOT NULL,source_kind varchar(30) NOT NULL CHECK(source_kind='OFFER'),source_id uuid NOT NULL,
 candidate_id uuid NOT NULL,legal_entity_id uuid NOT NULL,branch_id uuid NOT NULL,document_id uuid NOT NULL,render_context jsonb NOT NULL,
 created_by uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),UNIQUE(tenant_id,id),UNIQUE(tenant_id,source_kind,source_id),UNIQUE(tenant_id,document_id),
 FOREIGN KEY(tenant_id,template_version_id) REFERENCES hr_letter_template_versions(tenant_id,id),FOREIGN KEY(tenant_id,source_id) REFERENCES job_offer_versions(tenant_id,id),
 FOREIGN KEY(tenant_id,candidate_id) REFERENCES candidates(tenant_id,id),FOREIGN KEY(tenant_id,document_id) REFERENCES private_generated_documents(tenant_id,id),
 FOREIGN KEY(tenant_id,branch_id,legal_entity_id) REFERENCES branches(tenant_id,id,legal_entity_id),FOREIGN KEY(tenant_id,created_by) REFERENCES tenant_memberships(tenant_id,user_id)
);
ALTER TABLE generated_hr_letters ENABLE ROW LEVEL SECURITY;ALTER TABLE generated_hr_letters FORCE ROW LEVEL SECURITY;
CREATE POLICY issued_letter_read ON generated_hr_letters FOR SELECT USING(time_scope(tenant_id,branch_id,legal_entity_id) AND has_permission(tenant_id,'recruitment.offer.view') AND has_permission(tenant_id,'recruitment.compensation.view'));
CREATE POLICY issued_letter_insert ON generated_hr_letters FOR INSERT WITH CHECK(time_scope(tenant_id,branch_id,legal_entity_id) AND has_permission(tenant_id,'hr.letter.generate') AND has_permission(tenant_id,'recruitment.compensation.view') AND EXISTS(SELECT 1 FROM job_offer_versions v WHERE v.tenant_id=generated_hr_letters.tenant_id AND v.id=source_id AND v.status='APPROVED'));
GRANT SELECT,INSERT ON generated_hr_letters TO hrerp_app;
CREATE POLICY hr_letter_document_insert ON private_generated_documents FOR INSERT WITH CHECK(purpose='HR_LETTER' AND has_permission(tenant_id,'hr.letter.generate') AND has_permission(tenant_id,'recruitment.compensation.view') AND time_scope(tenant_id,branch_id,legal_entity_id) AND EXISTS(SELECT 1 FROM job_offers o JOIN job_offer_versions v ON v.tenant_id=o.tenant_id AND v.offer_id=o.id AND v.version=o.latest_version WHERE o.tenant_id=private_generated_documents.tenant_id AND o.candidate_id=private_generated_documents.candidate_id AND o.legal_entity_id=private_generated_documents.legal_entity_id AND o.branch_id=private_generated_documents.branch_id AND v.status='APPROVED'));
CREATE POLICY hr_letter_document_read ON private_generated_documents FOR SELECT USING(purpose='HR_LETTER' AND has_permission(tenant_id,'recruitment.compensation.view') AND EXISTS(SELECT 1 FROM generated_hr_letters l WHERE l.tenant_id=private_generated_documents.tenant_id AND l.document_id=private_generated_documents.id));
CREATE POLICY offer_capacity_update ON job_openings FOR UPDATE USING(time_scope(tenant_id,branch_id,legal_entity_id) AND (has_permission(tenant_id,'recruitment.offer.update') OR has_permission(tenant_id,'recruitment.offer.record_response'))) WITH CHECK(authenticated_tenant(tenant_id));
CREATE POLICY offer_selection_update ON candidate_selections FOR UPDATE USING(time_scope(tenant_id,branch_id,legal_entity_id) AND (has_permission(tenant_id,'recruitment.offer.update') OR has_permission(tenant_id,'recruitment.offer.record_response'))) WITH CHECK(authenticated_tenant(tenant_id));
CREATE POLICY offer_application_update ON candidate_applications FOR UPDATE USING((has_permission(tenant_id,'recruitment.offer.update') OR has_permission(tenant_id,'recruitment.offer.record_response')) AND EXISTS(SELECT 1 FROM job_offers o WHERE o.tenant_id=candidate_applications.tenant_id AND o.application_id=candidate_applications.id)) WITH CHECK(authenticated_tenant(tenant_id));
CREATE POLICY offer_application_event_insert ON candidate_events FOR INSERT WITH CHECK(authenticated_tenant(tenant_id) AND (has_permission(tenant_id,'recruitment.offer.update') OR has_permission(tenant_id,'recruitment.offer.record_response')) AND EXISTS(SELECT 1 FROM job_offers o WHERE o.tenant_id=candidate_events.tenant_id AND o.application_id=candidate_events.application_id AND o.candidate_id=candidate_events.candidate_id));
CREATE POLICY offer_requester_withdraw ON workflow_instances FOR UPDATE USING(authenticated_tenant(tenant_id) AND domain='RECRUITMENT_OFFER' AND status='PENDING' AND has_permission(tenant_id,'recruitment.offer.update') AND requester_id IN(SELECT id FROM tenant_memberships WHERE tenant_id=workflow_instances.tenant_id)) WITH CHECK(authenticated_tenant(tenant_id) AND status='CANCELLED');

