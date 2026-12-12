INSERT INTO permissions(code,module) VALUES
 ('hr.letter.template.view','hr'),('hr.letter.template.create','hr'),('hr.letter.template.update','hr'),
 ('hr.letter.template.publish','hr'),('hr.letter.generate','hr');

CREATE TABLE hr_letter_templates(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,code varchar(40) NOT NULL,letter_type varchar(40) NOT NULL,
 legal_entity_id uuid NOT NULL,language varchar(12) NOT NULL,latest_version integer NOT NULL DEFAULT 1 CHECK(latest_version>0),
 created_by uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),
 CHECK(code ~ '^[A-Z][A-Z0-9_]{1,39}$'),
 CHECK(letter_type IN('OFFER_LETTER','APPOINTMENT_LETTER','JOINING_LETTER','WELCOME_LETTER','CONFIRMATION_LETTER','PROMOTION_LETTER','TRANSFER_LETTER','SALARY_REVISION_LETTER','EXPERIENCE_CERTIFICATE','RELIEVING_LETTER','GENERAL_HR_LETTER')),
 UNIQUE(tenant_id,id),UNIQUE(tenant_id,code),FOREIGN KEY(tenant_id,legal_entity_id) REFERENCES legal_entities(tenant_id,id),
 FOREIGN KEY(tenant_id,created_by) REFERENCES tenant_memberships(tenant_id,user_id)
);
CREATE TABLE hr_letter_template_versions(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,template_id uuid NOT NULL,version integer NOT NULL CHECK(version>0),
 status varchar(12) NOT NULL DEFAULT 'DRAFT' CHECK(status IN('DRAFT','PUBLISHED','ARCHIVED')),
 configuration jsonb NOT NULL,effective_from date NOT NULL,row_version bigint NOT NULL DEFAULT 0,
 published_at timestamptz,created_by uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),updated_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(tenant_id,id),UNIQUE(tenant_id,template_id,version),
 CHECK((status='DRAFT' AND published_at IS NULL) OR status='ARCHIVED' OR (status='PUBLISHED' AND published_at IS NOT NULL)),
 FOREIGN KEY(tenant_id,template_id) REFERENCES hr_letter_templates(tenant_id,id),
 FOREIGN KEY(tenant_id,created_by) REFERENCES tenant_memberships(tenant_id,user_id)
);
CREATE UNIQUE INDEX hr_letter_one_draft ON hr_letter_template_versions(tenant_id,template_id) WHERE status='DRAFT';
CREATE TABLE hr_letter_template_events(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,template_id uuid NOT NULL,version_id uuid NOT NULL,action varchar(30) NOT NULL,
 reason varchar(1000) NOT NULL,actor_id uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),
 FOREIGN KEY(tenant_id,template_id) REFERENCES hr_letter_templates(tenant_id,id),
 FOREIGN KEY(tenant_id,version_id) REFERENCES hr_letter_template_versions(tenant_id,id),
 FOREIGN KEY(tenant_id,actor_id) REFERENCES tenant_memberships(tenant_id,user_id)
);
CREATE INDEX hr_letter_version_list ON hr_letter_template_versions(tenant_id,template_id,version DESC);
ALTER TABLE hr_letter_templates ENABLE ROW LEVEL SECURITY;ALTER TABLE hr_letter_templates FORCE ROW LEVEL SECURITY;
CREATE POLICY letter_template_read ON hr_letter_templates FOR SELECT USING(has_permission(tenant_id,'hr.letter.template.view') AND (time_scope(tenant_id,NULL,legal_entity_id) OR EXISTS(SELECT 1 FROM branches b WHERE b.tenant_id=hr_letter_templates.tenant_id AND b.legal_entity_id=hr_letter_templates.legal_entity_id AND time_scope(b.tenant_id,b.id,b.legal_entity_id))));
CREATE POLICY letter_template_insert ON hr_letter_templates FOR INSERT WITH CHECK(time_scope(tenant_id,NULL,legal_entity_id) AND has_permission(tenant_id,'hr.letter.template.create'));
CREATE POLICY letter_template_update ON hr_letter_templates FOR UPDATE USING(time_scope(tenant_id,NULL,legal_entity_id) AND has_permission(tenant_id,'hr.letter.template.update')) WITH CHECK(authenticated_tenant(tenant_id));
GRANT SELECT,INSERT,UPDATE(latest_version) ON hr_letter_templates TO hrerp_app;
ALTER TABLE hr_letter_template_versions ENABLE ROW LEVEL SECURITY;ALTER TABLE hr_letter_template_versions FORCE ROW LEVEL SECURITY;
CREATE POLICY letter_version_read ON hr_letter_template_versions FOR SELECT USING(EXISTS(SELECT 1 FROM hr_letter_templates t WHERE t.tenant_id=hr_letter_template_versions.tenant_id AND t.id=template_id));
CREATE POLICY letter_version_insert ON hr_letter_template_versions FOR INSERT WITH CHECK(status='DRAFT' AND published_at IS NULL AND (has_permission(tenant_id,'hr.letter.template.create') OR has_permission(tenant_id,'hr.letter.template.update')) AND EXISTS(SELECT 1 FROM hr_letter_templates t WHERE t.tenant_id=hr_letter_template_versions.tenant_id AND t.id=template_id));
CREATE POLICY letter_version_update ON hr_letter_template_versions FOR UPDATE USING(EXISTS(SELECT 1 FROM hr_letter_templates t WHERE t.tenant_id=hr_letter_template_versions.tenant_id AND t.id=template_id) AND ((status='DRAFT' AND has_permission(tenant_id,'hr.letter.template.update')) OR has_permission(tenant_id,'hr.letter.template.publish'))) WITH CHECK(authenticated_tenant(tenant_id) AND ((status='DRAFT' AND has_permission(tenant_id,'hr.letter.template.update')) OR (status IN('PUBLISHED','ARCHIVED') AND has_permission(tenant_id,'hr.letter.template.publish'))));
GRANT SELECT,INSERT,UPDATE(configuration,effective_from,status,published_at,row_version,updated_at) ON hr_letter_template_versions TO hrerp_app;
CREATE FUNCTION preserve_published_hr_template() RETURNS trigger LANGUAGE plpgsql SET search_path=public,pg_temp AS $$
BEGIN
 IF OLD.status<>'DRAFT' AND (NEW.configuration IS DISTINCT FROM OLD.configuration OR NEW.effective_from<>OLD.effective_from OR NEW.published_at IS DISTINCT FROM OLD.published_at OR NEW.status<>'ARCHIVED') THEN
  RAISE EXCEPTION 'Published HR letter versions are immutable; create a new draft';
 END IF;
 IF OLD.status='ARCHIVED' OR NEW.row_version<>OLD.row_version+1 THEN RAISE EXCEPTION 'Archived version or invalid optimistic version'; END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER preserve_hr_letter_template BEFORE UPDATE ON hr_letter_template_versions FOR EACH ROW EXECUTE FUNCTION preserve_published_hr_template();
ALTER TABLE hr_letter_template_events ENABLE ROW LEVEL SECURITY;ALTER TABLE hr_letter_template_events FORCE ROW LEVEL SECURITY;
CREATE POLICY letter_event_read ON hr_letter_template_events FOR SELECT USING(EXISTS(SELECT 1 FROM hr_letter_templates t WHERE t.tenant_id=hr_letter_template_events.tenant_id AND t.id=template_id));
CREATE POLICY letter_event_insert ON hr_letter_template_events FOR INSERT WITH CHECK(authenticated_tenant(tenant_id) AND (has_permission(tenant_id,'hr.letter.template.create') OR has_permission(tenant_id,'hr.letter.template.update') OR has_permission(tenant_id,'hr.letter.template.publish')) AND EXISTS(SELECT 1 FROM hr_letter_templates t WHERE t.tenant_id=hr_letter_template_events.tenant_id AND t.id=template_id));
GRANT SELECT,INSERT ON hr_letter_template_events TO hrerp_app;
