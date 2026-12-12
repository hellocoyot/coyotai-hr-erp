-- A narrow SECURITY DEFINER directory avoids granting runtime broad identity SELECT.
-- Definer policies remain bounded to the verified transaction tenant. The function
-- checks the original issuer/subject's explicit role assignments before returning names.
CREATE POLICY migration_tenant_directory ON tenant_memberships FOR SELECT TO hrerp_migrator
 USING(tenant_id=nullif(current_setting('app.tenant_id',true),'')::uuid);
CREATE POLICY migration_account_directory ON user_accounts FOR SELECT TO hrerp_migrator
 USING(id IN (SELECT user_id FROM tenant_memberships WHERE tenant_id=nullif(current_setting('app.tenant_id',true),'')::uuid));

CREATE FUNCTION authorized_membership_directory(selected_tenant uuid)
RETURNS TABLE(membership_id uuid,display_name varchar,status varchar)
LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path=pg_catalog,public AS $$
BEGIN
 IF selected_tenant IS DISTINCT FROM nullif(current_setting('app.tenant_id',true),'')::uuid
 OR NOT EXISTS (
  SELECT 1 FROM public.tenant_memberships m
  JOIN public.user_accounts u ON u.id=m.user_id
  JOIN public.tenants t ON t.id=m.tenant_id
  JOIN public.user_role_assignments a ON a.tenant_id=m.tenant_id AND a.membership_id=m.id
  JOIN public.roles r ON r.tenant_id=a.tenant_id AND r.id=a.role_id
  JOIN public.role_permissions p ON p.tenant_id=r.tenant_id AND p.role_id=r.id
  WHERE m.tenant_id=selected_tenant AND m.status='ACTIVE' AND u.status='ACTIVE' AND r.status='ACTIVE'
   AND t.status IN ('ACTIVE','TRIAL')
   AND u.issuer=current_setting('app.issuer',true) AND u.subject=current_setting('app.subject',true)
   AND p.permission_code IN ('employee.account.manage','onboarding.create','onboarding.template.manage')
 ) THEN RAISE insufficient_privilege USING MESSAGE='Membership directory access denied'; END IF;
 RETURN QUERY SELECT m.id,u.display_name,m.status FROM public.tenant_memberships m
 JOIN public.user_accounts u ON u.id=m.user_id
 WHERE m.tenant_id=selected_tenant AND m.status='ACTIVE' AND u.status='ACTIVE'
 ORDER BY u.display_name,m.id;
END;
$$;
REVOKE ALL ON FUNCTION authorized_membership_directory(uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION authorized_membership_directory(uuid) TO hrerp_app;
