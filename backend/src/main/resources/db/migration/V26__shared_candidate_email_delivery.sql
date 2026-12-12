INSERT INTO permissions(code,module) VALUES('notification.email.configure','notification'),('recruitment.communication.view','recruitment'),('recruitment.communication.send','recruitment');
CREATE TABLE notification_email_templates(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,code varchar(40) NOT NULL,version integer NOT NULL CHECK(version>0),
 name varchar(200) NOT NULL,kind varchar(20) NOT NULL CHECK(kind IN('GENERAL','INTERVIEW','OFFER')),
 subject varchar(200) NOT NULL,body varchar(10000) NOT NULL,created_by uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(tenant_id,id),UNIQUE(tenant_id,code,version),FOREIGN KEY(tenant_id) REFERENCES tenants(id),FOREIGN KEY(tenant_id,created_by) REFERENCES tenant_memberships(tenant_id,user_id)
);
ALTER TABLE notification_email_templates ENABLE ROW LEVEL SECURITY;ALTER TABLE notification_email_templates FORCE ROW LEVEL SECURITY;
CREATE POLICY email_template_read ON notification_email_templates FOR SELECT USING(authenticated_tenant(tenant_id) AND (has_permission(tenant_id,'notification.email.configure') OR has_permission(tenant_id,'recruitment.communication.view')));
CREATE POLICY email_template_insert ON notification_email_templates FOR INSERT WITH CHECK(time_scope(tenant_id,NULL,NULL) AND has_permission(tenant_id,'notification.email.configure'));
GRANT SELECT,INSERT ON notification_email_templates TO hrerp_app;
CREATE TABLE outbound_mail(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,request_key uuid NOT NULL,creation_fingerprint varchar(64) NOT NULL,
 candidate_id uuid NOT NULL,application_id uuid,template_id uuid NOT NULL,legal_entity_id uuid NOT NULL,branch_id uuid NOT NULL,
 recipient varchar(254) NOT NULL,subject varchar(300) NOT NULL,body varchar(15000) NOT NULL,
 status varchar(20) NOT NULL CHECK(status IN('QUEUED','SENDING','SMTP_ACCEPTED','FAILED','UNCERTAIN','CANCELLED')),
 version bigint NOT NULL DEFAULT 0,attempt_id uuid,claimed_by uuid,started_at timestamptz,last_error varchar(100),
 created_by uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),UNIQUE(tenant_id,id),UNIQUE(tenant_id,request_key),
 FOREIGN KEY(tenant_id,candidate_id) REFERENCES candidates(tenant_id,id),FOREIGN KEY(tenant_id,application_id) REFERENCES candidate_applications(tenant_id,id),
 FOREIGN KEY(tenant_id,template_id) REFERENCES notification_email_templates(tenant_id,id),FOREIGN KEY(tenant_id,legal_entity_id) REFERENCES legal_entities(tenant_id,id),
 FOREIGN KEY(tenant_id,branch_id) REFERENCES branches(tenant_id,id),FOREIGN KEY(tenant_id,created_by) REFERENCES tenant_memberships(tenant_id,user_id),FOREIGN KEY(tenant_id,claimed_by) REFERENCES tenant_memberships(tenant_id,user_id)
);
CREATE TABLE outbound_mail_events(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,mail_id uuid NOT NULL,attempt_id uuid,action varchar(30) NOT NULL,detail varchar(1000) NOT NULL,
 actor_id uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),FOREIGN KEY(tenant_id,mail_id) REFERENCES outbound_mail(tenant_id,id),FOREIGN KEY(tenant_id,actor_id) REFERENCES tenant_memberships(tenant_id,user_id)
);
ALTER TABLE outbound_mail ENABLE ROW LEVEL SECURITY;ALTER TABLE outbound_mail FORCE ROW LEVEL SECURITY;
CREATE POLICY outbound_read ON outbound_mail FOR SELECT USING(time_scope(tenant_id,branch_id,legal_entity_id) AND has_permission(tenant_id,'recruitment.communication.view') AND EXISTS(SELECT 1 FROM candidates c WHERE c.tenant_id=outbound_mail.tenant_id AND c.id=candidate_id));
CREATE POLICY outbound_insert ON outbound_mail FOR INSERT WITH CHECK(time_scope(tenant_id,branch_id,legal_entity_id) AND has_permission(tenant_id,'recruitment.communication.send') AND status='QUEUED' AND EXISTS(SELECT 1 FROM candidates c WHERE c.tenant_id=outbound_mail.tenant_id AND c.id=candidate_id));
CREATE POLICY outbound_update ON outbound_mail FOR UPDATE USING(time_scope(tenant_id,branch_id,legal_entity_id) AND has_permission(tenant_id,'recruitment.communication.send')) WITH CHECK(authenticated_tenant(tenant_id));
GRANT SELECT,INSERT,UPDATE(status,version,attempt_id,claimed_by,started_at,last_error) ON outbound_mail TO hrerp_app;
ALTER TABLE outbound_mail_events ENABLE ROW LEVEL SECURITY;ALTER TABLE outbound_mail_events FORCE ROW LEVEL SECURITY;
CREATE POLICY outbound_event_read ON outbound_mail_events FOR SELECT USING(EXISTS(SELECT 1 FROM outbound_mail m WHERE m.tenant_id=outbound_mail_events.tenant_id AND m.id=mail_id));
CREATE POLICY outbound_event_insert ON outbound_mail_events FOR INSERT WITH CHECK(has_permission(tenant_id,'recruitment.communication.send') AND EXISTS(SELECT 1 FROM outbound_mail m WHERE m.tenant_id=outbound_mail_events.tenant_id AND m.id=mail_id));
GRANT SELECT,INSERT ON outbound_mail_events TO hrerp_app;
CREATE INDEX outbound_candidate_idx ON outbound_mail(tenant_id,candidate_id,created_at,id);
