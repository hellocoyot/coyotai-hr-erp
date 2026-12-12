INSERT INTO permissions(code,module) VALUES('recruitment.candidate.merge','recruitment'),('recruitment.document.view','recruitment'),('recruitment.document.manage','recruitment');
ALTER TABLE candidate_events ADD COLUMN request_key uuid;
CREATE UNIQUE INDEX candidate_note_request_idx ON candidate_events(tenant_id,request_key) WHERE request_key IS NOT NULL;
ALTER TABLE candidates ADD COLUMN merged_into_id uuid;
ALTER TABLE candidates ADD FOREIGN KEY(tenant_id,merged_into_id) REFERENCES candidates(tenant_id,id);
ALTER TABLE candidates ADD CHECK(merged_into_id IS NULL OR (merged_into_id<>id AND status='ARCHIVED'));
GRANT UPDATE(merged_into_id) ON candidates TO hrerp_app;
CREATE TABLE candidate_merge_reviews(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,primary_candidate_id uuid NOT NULL,merged_candidate_id uuid NOT NULL,
 primary_version bigint NOT NULL,merged_version bigint NOT NULL,fields text[] NOT NULL,reason varchar(1000) NOT NULL,
 actor_id uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),UNIQUE(tenant_id,merged_candidate_id),
 FOREIGN KEY(tenant_id,primary_candidate_id) REFERENCES candidates(tenant_id,id),FOREIGN KEY(tenant_id,merged_candidate_id) REFERENCES candidates(tenant_id,id),
 FOREIGN KEY(tenant_id,actor_id) REFERENCES tenant_memberships(tenant_id,user_id),CHECK(primary_candidate_id<>merged_candidate_id)
);
ALTER TABLE candidate_merge_reviews ENABLE ROW LEVEL SECURITY;ALTER TABLE candidate_merge_reviews FORCE ROW LEVEL SECURITY;
CREATE POLICY merge_review_read ON candidate_merge_reviews FOR SELECT USING(time_scope(tenant_id,NULL,NULL) AND has_permission(tenant_id,'recruitment.candidate.merge'));
CREATE POLICY merge_review_insert ON candidate_merge_reviews FOR INSERT WITH CHECK(time_scope(tenant_id,NULL,NULL) AND has_permission(tenant_id,'recruitment.candidate.merge'));
GRANT SELECT,INSERT ON candidate_merge_reviews TO hrerp_app;

-- Extend the canonical private store. Payslip rights never authorize candidate documents.
ALTER TABLE private_generated_documents ALTER COLUMN employee_id DROP NOT NULL;
ALTER TABLE private_generated_documents ADD COLUMN candidate_id uuid;
ALTER TABLE private_generated_documents ADD FOREIGN KEY(tenant_id,candidate_id) REFERENCES candidates(tenant_id,id);
ALTER TABLE private_generated_documents DROP CONSTRAINT private_generated_documents_purpose_check;
ALTER TABLE private_generated_documents ADD CHECK((purpose='PAYSLIP' AND employee_id IS NOT NULL AND candidate_id IS NULL) OR (purpose IN('CANDIDATE_RESUME','CANDIDATE_ATTACHMENT') AND candidate_id IS NOT NULL AND employee_id IS NULL));
DROP POLICY generated_document_insert ON private_generated_documents;
DROP POLICY generated_document_read ON private_generated_documents;
CREATE POLICY generated_document_insert ON private_generated_documents FOR INSERT WITH CHECK(purpose='PAYSLIP' AND time_scope(tenant_id,branch_id,legal_entity_id) AND has_permission(tenant_id,'payroll.payslip.generate'));
CREATE POLICY generated_document_read ON private_generated_documents FOR SELECT USING(purpose='PAYSLIP' AND authenticated_tenant(tenant_id) AND ((time_scope(tenant_id,branch_id,legal_entity_id) AND has_permission(tenant_id,'payroll.payslip.download')) OR (has_permission(tenant_id,'ess.payroll.payslip.view') AND own_employee(tenant_id,employee_id) AND EXISTS(SELECT 1 FROM payroll_payslips p WHERE p.tenant_id=private_generated_documents.tenant_id AND p.document_id=private_generated_documents.id AND p.released_at IS NOT NULL))));
CREATE POLICY candidate_document_insert ON private_generated_documents FOR INSERT WITH CHECK(purpose IN('CANDIDATE_RESUME','CANDIDATE_ATTACHMENT') AND has_permission(tenant_id,'recruitment.document.manage') AND time_scope(tenant_id,branch_id,legal_entity_id) AND EXISTS(SELECT 1 FROM candidates c WHERE c.tenant_id=private_generated_documents.tenant_id AND c.id=candidate_id AND c.status='ACTIVE' AND c.branch_id=private_generated_documents.branch_id AND c.legal_entity_id=private_generated_documents.legal_entity_id));
CREATE POLICY candidate_document_read ON private_generated_documents FOR SELECT USING(purpose IN('CANDIDATE_RESUME','CANDIDATE_ATTACHMENT') AND has_permission(tenant_id,'recruitment.document.view') AND EXISTS(SELECT 1 FROM candidates c WHERE c.tenant_id=private_generated_documents.tenant_id AND c.id=candidate_id));
CREATE TABLE candidate_document_versions(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,candidate_id uuid NOT NULL,document_id uuid NOT NULL,request_key uuid NOT NULL,
 kind varchar(20) NOT NULL CHECK(kind IN('RESUME','ATTACHMENT')),version integer NOT NULL CHECK(version>0),reason varchar(1000) NOT NULL,
 created_by uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),UNIQUE(tenant_id,id),UNIQUE(tenant_id,request_key),UNIQUE(tenant_id,candidate_id,kind,version),
 FOREIGN KEY(tenant_id,candidate_id) REFERENCES candidates(tenant_id,id),FOREIGN KEY(tenant_id,document_id) REFERENCES private_generated_documents(tenant_id,id),FOREIGN KEY(tenant_id,created_by) REFERENCES tenant_memberships(tenant_id,user_id)
);
CREATE TABLE application_document_links(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,application_id uuid NOT NULL,document_version_id uuid NOT NULL,created_by uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(tenant_id,application_id,document_version_id),FOREIGN KEY(tenant_id,application_id) REFERENCES candidate_applications(tenant_id,id),FOREIGN KEY(tenant_id,document_version_id) REFERENCES candidate_document_versions(tenant_id,id),FOREIGN KEY(tenant_id,created_by) REFERENCES tenant_memberships(tenant_id,user_id)
);
ALTER TABLE candidate_document_versions ENABLE ROW LEVEL SECURITY;ALTER TABLE candidate_document_versions FORCE ROW LEVEL SECURITY;
CREATE POLICY candidate_version_read ON candidate_document_versions FOR SELECT USING(has_permission(tenant_id,'recruitment.document.view') AND EXISTS(SELECT 1 FROM candidates c WHERE c.tenant_id=candidate_document_versions.tenant_id AND c.id=candidate_id));
CREATE POLICY candidate_version_insert ON candidate_document_versions FOR INSERT WITH CHECK(has_permission(tenant_id,'recruitment.document.manage') AND EXISTS(SELECT 1 FROM candidates c WHERE c.tenant_id=candidate_document_versions.tenant_id AND c.id=candidate_id AND time_scope(c.tenant_id,c.branch_id,c.legal_entity_id)));
GRANT SELECT,INSERT ON candidate_document_versions TO hrerp_app;
ALTER TABLE application_document_links ENABLE ROW LEVEL SECURITY;ALTER TABLE application_document_links FORCE ROW LEVEL SECURITY;
CREATE POLICY application_document_read ON application_document_links FOR SELECT USING(has_permission(tenant_id,'recruitment.document.view') AND EXISTS(SELECT 1 FROM candidate_applications a WHERE a.tenant_id=application_document_links.tenant_id AND a.id=application_id));
CREATE POLICY application_document_insert ON application_document_links FOR INSERT WITH CHECK(has_permission(tenant_id,'recruitment.document.manage') AND has_permission(tenant_id,'recruitment.candidate.manage') AND EXISTS(SELECT 1 FROM candidate_applications a WHERE a.tenant_id=application_document_links.tenant_id AND a.id=application_id) AND EXISTS(SELECT 1 FROM candidate_document_versions d WHERE d.tenant_id=application_document_links.tenant_id AND d.id=document_version_id));
GRANT SELECT,INSERT ON application_document_links TO hrerp_app;
