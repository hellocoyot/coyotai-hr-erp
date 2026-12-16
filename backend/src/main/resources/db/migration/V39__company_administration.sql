-- Phase 0: company profile editing, company audit log, company settings, company documents and custom fields.

INSERT INTO permissions(code,module) VALUES
 ('audit.view','audit'),
 ('document.view','document'),
 ('document.manage','document'),
 ('ess.document.view','ess');

-- ---- 1. company profile
ALTER TABLE organization_profiles
 ADD COLUMN industry varchar(100),
 ADD COLUMN state varchar(100),
 ADD COLUMN address varchar(500),
 ADD COLUMN email varchar(254),
 ADD COLUMN phone varchar(30),
 ADD COLUMN website varchar(200),
 ADD COLUMN default_language varchar(10) NOT NULL DEFAULT 'en',
 ADD COLUMN logo bytea CHECK(octet_length(logo)<=204800),
 ADD COLUMN logo_type varchar(20) CHECK(logo_type IN ('image/png','image/jpeg')),
 ADD CHECK((logo IS NULL)=(logo_type IS NULL));

-- Until now any whole-company member could write the profile at database level. Reading stays as it was;
-- writing now needs organization.manage, and nobody creates or deletes a profile (the platform creates it).
DROP POLICY profile_isolation ON organization_profiles;
CREATE POLICY profile_read ON organization_profiles FOR SELECT TO hrerp_app USING(authorized_tenant(tenant_id));
CREATE POLICY profile_update ON organization_profiles FOR UPDATE TO hrerp_app
 USING(authorized_tenant(tenant_id) AND has_permission(tenant_id,'organization.manage'))
 WITH CHECK(authorized_tenant(tenant_id) AND has_permission(tenant_id,'organization.manage'));

-- ---- 2. company audit log
ALTER TABLE audit_logs ADD COLUMN details varchar(1000);
DROP POLICY audit_read ON audit_logs;
CREATE POLICY audit_read ON audit_logs FOR SELECT TO hrerp_app
 USING(authorized_tenant(tenant_id) AND has_permission(tenant_id,'audit.view'));

-- Names of the people who appear in the log. The runtime account can only read its own user row.
CREATE FUNCTION audit_actor_names(selected_tenant uuid)
RETURNS TABLE(user_id uuid,display_name varchar)
LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path=pg_catalog,public AS $$
BEGIN
 IF selected_tenant IS DISTINCT FROM nullif(current_setting('app.tenant_id',true),'')::uuid
 THEN RAISE insufficient_privilege USING MESSAGE='Audit log access denied'; END IF;
 RETURN QUERY SELECT u.id,u.display_name FROM public.tenant_memberships m
  JOIN public.user_accounts u ON u.id=m.user_id WHERE m.tenant_id=selected_tenant;
END;
$$;
REVOKE ALL ON FUNCTION audit_actor_names(uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION audit_actor_names(uuid) TO hrerp_app;

-- ---- 3. company settings. The list of settings lives in the application; only chosen values are stored.
CREATE TABLE tenant_settings(
 tenant_id uuid NOT NULL REFERENCES tenants(id),
 setting_key varchar(80) NOT NULL,
 value varchar(500) NOT NULL,
 updated_by uuid NOT NULL,
 updated_at timestamptz NOT NULL DEFAULT now(),
 PRIMARY KEY(tenant_id,setting_key),
 FOREIGN KEY(tenant_id,updated_by) REFERENCES tenant_memberships(tenant_id,user_id)
);
ALTER TABLE tenant_settings ENABLE ROW LEVEL SECURITY;
ALTER TABLE tenant_settings FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_settings_read ON tenant_settings FOR SELECT USING(authenticated_tenant(tenant_id));
CREATE POLICY tenant_settings_insert ON tenant_settings FOR INSERT WITH CHECK(has_permission(tenant_id,'configuration.manage'));
CREATE POLICY tenant_settings_update ON tenant_settings FOR UPDATE
 USING(has_permission(tenant_id,'configuration.manage')) WITH CHECK(has_permission(tenant_id,'configuration.manage'));
CREATE POLICY tenant_settings_delete ON tenant_settings FOR DELETE USING(has_permission(tenant_id,'configuration.manage'));
GRANT SELECT,INSERT,UPDATE,DELETE ON tenant_settings TO hrerp_app;

-- ---- 4. company documents, stored in the existing private document store
ALTER TABLE private_generated_documents ALTER COLUMN legal_entity_id DROP NOT NULL;
ALTER TABLE private_generated_documents ALTER COLUMN branch_id DROP NOT NULL;
ALTER TABLE private_generated_documents DROP CONSTRAINT private_document_subject_purpose;
ALTER TABLE private_generated_documents ADD CONSTRAINT private_document_subject_purpose CHECK(
 (purpose='COMPANY_DOCUMENT' AND employee_id IS NULL AND candidate_id IS NULL AND legal_entity_id IS NULL AND branch_id IS NULL) OR
 (legal_entity_id IS NOT NULL AND branch_id IS NOT NULL AND (
  (purpose='PAYSLIP' AND employee_id IS NOT NULL AND candidate_id IS NULL) OR
  (purpose IN('CANDIDATE_RESUME','CANDIDATE_ATTACHMENT') AND candidate_id IS NOT NULL AND employee_id IS NULL) OR
  (purpose='HR_LETTER' AND ((candidate_id IS NOT NULL AND employee_id IS NULL) OR (employee_id IS NOT NULL AND candidate_id IS NULL))))));
ALTER TABLE private_generated_documents DROP CONSTRAINT private_generated_documents_media_type_check;
ALTER TABLE private_generated_documents ADD CONSTRAINT private_generated_documents_media_type_check CHECK(
 media_type='application/pdf' OR (purpose='COMPANY_DOCUMENT' AND media_type IN('image/png','image/jpeg')));

CREATE TABLE company_documents(
 id uuid PRIMARY KEY,
 tenant_id uuid NOT NULL REFERENCES tenants(id),
 document_id uuid NOT NULL,
 title varchar(150) NOT NULL CHECK(btrim(title)<>''),
 category varchar(60) NOT NULL CHECK(btrim(category)<>''),
 visibility varchar(10) NOT NULL CHECK(visibility IN('ADMINS','EMPLOYEES')),
 status varchar(10) NOT NULL DEFAULT 'ACTIVE' CHECK(status IN('ACTIVE','ARCHIVED')),
 version bigint NOT NULL DEFAULT 0,
 created_by uuid NOT NULL,
 created_at timestamptz NOT NULL DEFAULT now(),
 updated_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(tenant_id,id),UNIQUE(tenant_id,document_id),
 FOREIGN KEY(tenant_id,document_id) REFERENCES private_generated_documents(tenant_id,id),
 FOREIGN KEY(tenant_id,created_by) REFERENCES tenant_memberships(tenant_id,user_id)
);
ALTER TABLE company_documents ENABLE ROW LEVEL SECURITY;
ALTER TABLE company_documents FORCE ROW LEVEL SECURITY;
CREATE POLICY company_documents_read ON company_documents FOR SELECT USING(
 has_permission(tenant_id,'document.view') OR has_permission(tenant_id,'document.manage')
 OR (has_permission(tenant_id,'ess.document.view') AND visibility='EMPLOYEES' AND status='ACTIVE'));
CREATE POLICY company_documents_insert ON company_documents FOR INSERT WITH CHECK(has_permission(tenant_id,'document.manage'));
CREATE POLICY company_documents_update ON company_documents FOR UPDATE
 USING(has_permission(tenant_id,'document.manage')) WITH CHECK(has_permission(tenant_id,'document.manage'));
GRANT SELECT,INSERT,UPDATE(title,category,visibility,status,version,updated_at) ON company_documents TO hrerp_app;

CREATE POLICY company_file_insert ON private_generated_documents FOR INSERT
 WITH CHECK(purpose='COMPANY_DOCUMENT' AND has_permission(tenant_id,'document.manage'));
-- A file is readable exactly when its company_documents row is (that table's own policy decides).
CREATE POLICY company_file_read ON private_generated_documents FOR SELECT USING(
 purpose='COMPANY_DOCUMENT' AND EXISTS(SELECT 1 FROM company_documents d
  WHERE d.tenant_id=private_generated_documents.tenant_id AND d.document_id=private_generated_documents.id));

-- ---- 5. custom fields
CREATE TABLE custom_fields(
 id uuid PRIMARY KEY,
 tenant_id uuid NOT NULL REFERENCES tenants(id),
 entity_type varchar(20) NOT NULL CHECK(entity_type='EMPLOYEE'),
 field_key varchar(40) NOT NULL CHECK(field_key ~ '^[a-z][a-z0-9_]{1,39}$'),
 label varchar(100) NOT NULL CHECK(btrim(label)<>''),
 field_type varchar(10) NOT NULL CHECK(field_type IN('TEXT','TEXTAREA','NUMBER','DATE','DROPDOWN','CHECKBOX')),
 required boolean NOT NULL DEFAULT false,
 status varchar(10) NOT NULL DEFAULT 'ACTIVE' CHECK(status IN('ACTIVE','INACTIVE')),
 default_value varchar(2000),
 options text[] NOT NULL DEFAULT '{}',
 display_order integer NOT NULL DEFAULT 0 CHECK(display_order BETWEEN 0 AND 10000),
 version bigint NOT NULL DEFAULT 0,
 UNIQUE(tenant_id,id),UNIQUE(tenant_id,entity_type,field_key)
);
CREATE TABLE employee_custom_values(
 tenant_id uuid NOT NULL REFERENCES tenants(id),
 employee_id uuid NOT NULL,
 field_id uuid NOT NULL,
 value varchar(2000) NOT NULL,
 updated_at timestamptz NOT NULL DEFAULT now(),
 PRIMARY KEY(tenant_id,employee_id,field_id),
 FOREIGN KEY(tenant_id,employee_id) REFERENCES employees(tenant_id,id),
 FOREIGN KEY(tenant_id,field_id) REFERENCES custom_fields(tenant_id,id)
);
ALTER TABLE custom_fields ENABLE ROW LEVEL SECURITY;
ALTER TABLE custom_fields FORCE ROW LEVEL SECURITY;
CREATE POLICY custom_fields_read ON custom_fields FOR SELECT USING(
 has_permission(tenant_id,'configuration.manage') OR has_permission(tenant_id,'employee.profile.view'));
CREATE POLICY custom_fields_insert ON custom_fields FOR INSERT WITH CHECK(has_permission(tenant_id,'configuration.manage'));
CREATE POLICY custom_fields_update ON custom_fields FOR UPDATE
 USING(has_permission(tenant_id,'configuration.manage')) WITH CHECK(has_permission(tenant_id,'configuration.manage'));
GRANT SELECT,INSERT,UPDATE ON custom_fields TO hrerp_app;

ALTER TABLE employee_custom_values ENABLE ROW LEVEL SECURITY;
ALTER TABLE employee_custom_values FORCE ROW LEVEL SECURITY;
CREATE POLICY custom_values_read ON employee_custom_values FOR SELECT USING(has_permission(tenant_id,'employee.profile.view'));
CREATE POLICY custom_values_insert ON employee_custom_values FOR INSERT WITH CHECK(has_permission(tenant_id,'employee.profile.update'));
CREATE POLICY custom_values_update ON employee_custom_values FOR UPDATE
 USING(has_permission(tenant_id,'employee.profile.update')) WITH CHECK(has_permission(tenant_id,'employee.profile.update'));
CREATE POLICY custom_values_delete ON employee_custom_values FOR DELETE USING(has_permission(tenant_id,'employee.profile.update'));
GRANT SELECT,INSERT,UPDATE,DELETE ON employee_custom_values TO hrerp_app;
