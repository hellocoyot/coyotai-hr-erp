-- OPTIONAL LOCAL DEMO ACCESS CHANGE. Requires explicit operator approval.
-- Run only against this project's loopback Docker Compose development database.
-- No employees, identity accounts, memberships, scopes or production roles are created.
BEGIN;
DO $$ BEGIN
 IF (SELECT count(*) FROM roles r JOIN tenants t ON t.id=r.tenant_id
     WHERE r.id=md5(t.id::text||':hr-admin')::uuid AND r.code='HR_ADMIN'
       AND ((t.id='10000000-0000-0000-0000-000000000001' AND t.code='NORTHSTAR')
         OR (t.id='10000000-0000-0000-0000-000000000002' AND t.code='ACADEMY')))<>2 THEN
  RAISE EXCEPTION 'Expected two local fixture HR roles; no permissions changed';
 END IF;
 IF EXISTS(SELECT 1 FROM roles r JOIN user_role_assignments a ON a.tenant_id=r.tenant_id AND a.role_id=r.id
   JOIN tenant_memberships m ON m.tenant_id=a.tenant_id AND m.id=a.membership_id JOIN user_accounts u ON u.id=m.user_id
   WHERE r.id=md5(r.tenant_id::text||':hr-admin')::uuid AND r.code='HR_ADMIN'
   AND r.tenant_id IN ('10000000-0000-0000-0000-000000000001','10000000-0000-0000-0000-000000000002')
   AND (u.id NOT IN ('20000000-0000-0000-0000-000000000001','20000000-0000-0000-0000-000000000002')
     OR u.issuer<>'http://localhost:8180/realms/hrerp' OR u.subject<>u.id::text
     OR m.status<>'ACTIVE' OR m.access_scope<>'TENANT'
     OR (u.id='20000000-0000-0000-0000-000000000002' AND m.tenant_id<>'10000000-0000-0000-0000-000000000002'))) THEN
  RAISE EXCEPTION 'Fixture role has unexpected recipients or scopes; no permissions changed';
 END IF;
END $$;
INSERT INTO role_permissions(tenant_id,role_id,permission_code)
SELECT r.tenant_id,r.id,p.code FROM roles r CROSS JOIN permissions p
WHERE r.id=md5(r.tenant_id::text||':hr-admin')::uuid AND r.code='HR_ADMIN'
AND r.tenant_id IN ('10000000-0000-0000-0000-000000000001','10000000-0000-0000-0000-000000000002')
AND p.code IN (
 'employee.account.manage','ess.dashboard.view','ess.profile.view','ess.profile.update',
 'ess.onboarding.view','ess.onboarding.task.update','notification.view',
 'onboarding.view','onboarding.create','onboarding.template.manage','onboarding.task.update','onboarding.task.verify','onboarding.complete',
 'time.configuration.view','time.configuration.manage','time.schedule.view','time.schedule.manage',
 'attendance.view','attendance.punch.record','attendance.process','attendance.finalize','attendance.reopen','attendance.export',
 'ess.attendance.view','ess.attendance.punch','ess.attendance.regularize',
 'workflow.view','workflow.manage','workflow.act',
 'leave.view','leave.configuration.manage','leave.balance.adjust','leave.accrue','leave.export','ess.leave.view','ess.leave.apply',
 'overtime.view','overtime.configuration.manage','overtime.export','ess.overtime.view','ess.overtime.apply')
ON CONFLICT DO NOTHING;
COMMIT;
