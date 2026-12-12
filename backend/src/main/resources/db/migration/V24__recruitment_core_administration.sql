-- Activation metadata is mutable; published definition content remains immutable.
CREATE TABLE recruitment_definition_availability(
 tenant_id uuid NOT NULL,version_id uuid NOT NULL,enabled boolean NOT NULL,version bigint NOT NULL DEFAULT 0,
 PRIMARY KEY(tenant_id,version_id),FOREIGN KEY(tenant_id,version_id) REFERENCES recruitment_definition_versions(tenant_id,id)
);
ALTER TABLE recruitment_definition_availability ENABLE ROW LEVEL SECURITY;
ALTER TABLE recruitment_definition_availability FORCE ROW LEVEL SECURITY;
CREATE POLICY availability_read ON recruitment_definition_availability FOR SELECT USING(authenticated_tenant(tenant_id));
CREATE POLICY availability_insert ON recruitment_definition_availability FOR INSERT WITH CHECK(time_scope(tenant_id,NULL,NULL) AND has_permission(tenant_id,'recruitment.configuration.view') AND (has_permission(tenant_id,'recruitment.configuration.manage') OR has_permission(tenant_id,'recruitment.pipeline.manage')));
CREATE POLICY availability_update ON recruitment_definition_availability FOR UPDATE USING(time_scope(tenant_id,NULL,NULL) AND has_permission(tenant_id,'recruitment.configuration.view') AND (has_permission(tenant_id,'recruitment.configuration.manage') OR has_permission(tenant_id,'recruitment.pipeline.manage'))) WITH CHECK(authenticated_tenant(tenant_id));
GRANT SELECT,INSERT,UPDATE ON recruitment_definition_availability TO hrerp_app;

-- A requester may withdraw their pending recruitment request without approval rights.
CREATE POLICY recruitment_requester_withdraw ON workflow_instances FOR UPDATE
 USING(authenticated_tenant(tenant_id) AND domain='RECRUITMENT_REQUISITION' AND status='PENDING'
  AND has_permission(tenant_id,'recruitment.requisition.manage') AND requester_id IN(SELECT id FROM tenant_memberships WHERE tenant_id=workflow_instances.tenant_id))
 WITH CHECK(authenticated_tenant(tenant_id) AND status='CANCELLED');

CREATE INDEX recruitment_event_resource_idx ON recruitment_events(tenant_id,resource_kind,resource_id,created_at,id);
CREATE INDEX candidate_event_resource_idx ON candidate_events(tenant_id,candidate_id,application_id,created_at,id);
