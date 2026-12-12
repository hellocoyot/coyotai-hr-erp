-- OPTIONAL LOCAL DEMO ACCESS CHANGE: explicit operator approval required.
-- Academy only. Existing dev.admin + academy.admin fixture HR role, unchanged TENANT scopes.
-- Grants candidate/contact and compensation access for synthetic browser QA.
-- Does not create accounts, employee links, memberships, roles or future lifecycle rights.
BEGIN;
DO $$ BEGIN
 IF (SELECT count(*) FROM permissions WHERE code IN(
   'recruitment.configuration.view','recruitment.configuration.manage','recruitment.pipeline.manage',
   'recruitment.requisition.view','recruitment.requisition.create','recruitment.requisition.manage','recruitment.requisition.approve',
   'recruitment.job.view','recruitment.job.manage','recruitment.candidate.view','recruitment.candidate.manage',
   'recruitment.compensation.view','recruitment.compensation.manage'))<>13 THEN
  RAISE EXCEPTION 'Deploy the recruitment migrations first; no permissions changed';
 END IF;
 IF (SELECT count(*) FROM roles r JOIN tenants t ON t.id=r.tenant_id
     WHERE t.id='10000000-0000-0000-0000-000000000002' AND t.code='ACADEMY'
       AND r.id=md5(t.id::text||':hr-admin')::uuid AND r.code='HR_ADMIN' AND r.status='ACTIVE')<>1 THEN
  RAISE EXCEPTION 'Expected the Academy local fixture HR role; no permissions changed';
 END IF;
 IF (SELECT count(*) FROM user_role_assignments a WHERE a.tenant_id='10000000-0000-0000-0000-000000000002'
      AND a.role_id=md5(a.tenant_id::text||':hr-admin')::uuid)<>2 THEN
  RAISE EXCEPTION 'Expected exactly two Academy fixture role recipients; no permissions changed';
 END IF;
 IF EXISTS(SELECT 1 FROM user_role_assignments a JOIN tenant_memberships m ON m.tenant_id=a.tenant_id AND m.id=a.membership_id
   JOIN user_accounts u ON u.id=m.user_id
   WHERE a.tenant_id='10000000-0000-0000-0000-000000000002' AND a.role_id=md5(a.tenant_id::text||':hr-admin')::uuid
   AND (u.id NOT IN('20000000-0000-0000-0000-000000000001','20000000-0000-0000-0000-000000000002')
    OR u.issuer<>'http://localhost:8180/realms/hrerp' OR u.subject<>u.id::text OR u.status<>'ACTIVE'
    OR m.status<>'ACTIVE' OR m.access_scope<>'TENANT')) THEN
  RAISE EXCEPTION 'Unexpected fixture identity, recipient or scope; no permissions changed';
 END IF;
END $$;
INSERT INTO role_permissions(tenant_id,role_id,permission_code)
SELECT r.tenant_id,r.id,p.code FROM roles r CROSS JOIN permissions p
WHERE r.tenant_id='10000000-0000-0000-0000-000000000002' AND r.id=md5(r.tenant_id::text||':hr-admin')::uuid AND r.code='HR_ADMIN'
AND p.code IN(
 'recruitment.configuration.view','recruitment.configuration.manage','recruitment.pipeline.manage',
 'recruitment.requisition.view','recruitment.requisition.create','recruitment.requisition.manage','recruitment.requisition.approve',
 'recruitment.job.view','recruitment.job.manage','recruitment.candidate.view','recruitment.candidate.manage',
 'recruitment.compensation.view','recruitment.compensation.manage')
ON CONFLICT DO NOTHING;
COMMIT;
