ALTER TABLE outbound_mail ADD COLUMN domain_kind varchar(20) NOT NULL DEFAULT 'GENERAL' CHECK(domain_kind IN('GENERAL','INTERVIEW','OFFER'));
ALTER TABLE outbound_mail ADD COLUMN domain_id uuid;
ALTER TABLE outbound_mail ADD COLUMN domain_version bigint;
ALTER TABLE outbound_mail ADD CHECK((domain_kind='GENERAL' AND domain_id IS NULL AND domain_version IS NULL) OR (domain_kind IN('INTERVIEW','OFFER') AND domain_id IS NOT NULL AND domain_version>=0));
ALTER TABLE recruitment_interviews ADD COLUMN communication_in_progress boolean NOT NULL DEFAULT false;
GRANT UPDATE(communication_in_progress) ON recruitment_interviews TO hrerp_app;
