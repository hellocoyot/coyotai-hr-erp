-- Phase 0: give an employee a login from the employee page.
-- user_accounts holds global identities (one per sign-in) and tenant_memberships places an identity in a
-- company. The runtime account can only read its own rows, so the two inserts happen in ONE narrow
-- SECURITY DEFINER function that refuses unless the caller is an active member of the verified company
-- holding both access.manage and employee.account.manage. Role assignment and the employee link are
-- inserted afterwards by the service under their normal row-level security.

-- The function runs as the migration login. Row-level security is forced on both tables, so the
-- migration login needs explicit INSERT policies, limited to the verified transaction company.
CREATE POLICY migration_account_insert ON user_accounts FOR INSERT TO hrerp_migrator
 WITH CHECK(nullif(current_setting('app.tenant_id',true),'') IS NOT NULL);
CREATE POLICY migration_membership_insert ON tenant_memberships FOR INSERT TO hrerp_migrator
 WITH CHECK(tenant_id=nullif(current_setting('app.tenant_id',true),'')::uuid);

CREATE FUNCTION provision_member_login(selected_tenant uuid,new_subject text,new_display_name text,new_scope text)
RETURNS uuid
LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path=pg_catalog,public AS $$
DECLARE
 caller_issuer text:=current_setting('app.issuer',true);
 caller_scope text;
 new_user uuid:=gen_random_uuid();
 new_membership uuid:=gen_random_uuid();
BEGIN
 IF selected_tenant IS DISTINCT FROM nullif(current_setting('app.tenant_id',true),'')::uuid
  OR new_scope NOT IN ('OWN','TENANT')
  OR coalesce(btrim(new_subject),'')='' OR coalesce(btrim(new_display_name),'')=''
 THEN RAISE insufficient_privilege USING MESSAGE='Login provisioning denied'; END IF;
 -- The caller must be an active member holding BOTH rights through active roles.
 SELECT m.access_scope INTO caller_scope
  FROM public.tenant_memberships m
  JOIN public.user_accounts u ON u.id=m.user_id
  JOIN public.tenants t ON t.id=m.tenant_id
  WHERE m.tenant_id=selected_tenant AND m.status='ACTIVE' AND u.status='ACTIVE' AND t.status IN ('ACTIVE','TRIAL')
   AND u.issuer=caller_issuer AND u.subject=current_setting('app.subject',true)
   AND (SELECT count(DISTINCT p.permission_code) FROM public.user_role_assignments a
         JOIN public.roles r ON r.tenant_id=a.tenant_id AND r.id=a.role_id AND r.status='ACTIVE'
         JOIN public.role_permissions p ON p.tenant_id=r.tenant_id AND p.role_id=r.id
         WHERE a.tenant_id=m.tenant_id AND a.membership_id=m.id
          AND p.permission_code IN ('access.manage','employee.account.manage'))=2;
 IF caller_scope IS NULL THEN RAISE insufficient_privilege USING MESSAGE='Login provisioning denied'; END IF;
 -- Whole-company data access can only be handed out by someone who has it themselves.
 IF new_scope='TENANT' AND caller_scope<>'TENANT'
 THEN RAISE insufficient_privilege USING MESSAGE='Login provisioning denied'; END IF;
 -- A duplicate issuer+subject raises a unique violation; the service reports it and undoes the login.
 INSERT INTO public.user_accounts(id,issuer,subject,display_name,status) VALUES(new_user,caller_issuer,new_subject,new_display_name,'ACTIVE');
 INSERT INTO public.tenant_memberships(id,tenant_id,user_id,status,access_scope) VALUES(new_membership,selected_tenant,new_user,'ACTIVE',new_scope);
 RETURN new_membership;
END;
$$;
REVOKE ALL ON FUNCTION provision_member_login(uuid,text,text,text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION provision_member_login(uuid,text,text,text) TO hrerp_app;
