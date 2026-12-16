-- Phase 0: a platform administrator must not also be a company member.
-- A login that holds the platform right cannot be named as a company's first administrator. (The platform screens
-- never create such a membership; operators who grant the platform right must first remove any company access, see
-- docs/OPERATIONS.md.) Same function and signature as V37, plus this one check.

CREATE OR REPLACE FUNCTION platform_create_tenant(p_code text,p_name text,p_status text,p_country text,p_currency text,
 p_time_zone text,p_admin_subject text,p_admin_display_name text,p_admin_existing boolean,p_correlation uuid)
RETURNS uuid
LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path=pg_catalog,public AS $$
DECLARE
 actor uuid:=public.platform_actor();
 actor_label text;
 v_issuer text:=current_setting('app.issuer',true);
 new_tenant uuid:=gen_random_uuid();
 new_user uuid:=gen_random_uuid();
 existing_user uuid;
 existing_status text;
 existing_is_platform boolean;
 new_membership uuid:=gen_random_uuid();
 admin_role uuid;
BEGIN
 IF actor IS NULL THEN RAISE insufficient_privilege USING MESSAGE='Platform access denied'; END IF;
 IF p_status NOT IN('TRIAL','ACTIVE') OR p_country !~ '^[A-Z]{2}$' OR p_currency !~ '^[A-Z]{3}$'
  OR p_code !~ '^[A-Z][A-Z0-9_]{1,39}$'
  OR coalesce(btrim(p_name),'')='' OR coalesce(btrim(p_admin_subject),'')='' OR coalesce(btrim(p_admin_display_name),'')=''
  OR NOT EXISTS(SELECT 1 FROM pg_catalog.pg_timezone_names z WHERE z.name=p_time_zone)
 THEN RAISE invalid_parameter_value USING MESSAGE='Invalid company details'; END IF;
 SELECT u.display_name INTO actor_label FROM public.user_accounts u WHERE u.id=actor;

 IF p_admin_existing THEN
  PERFORM set_config('app.platform_lookup_subject',btrim(p_admin_subject),true);
  -- While the lookup setting is on, the migration login can see exactly this one account (and so its platform entry).
  SELECT u.id,u.status,EXISTS(SELECT 1 FROM public.platform_admins a WHERE a.user_id=u.id AND a.status='ACTIVE')
   INTO existing_user,existing_status,existing_is_platform FROM public.user_accounts u
   WHERE u.issuer=v_issuer AND u.subject=btrim(p_admin_subject);
  PERFORM set_config('app.platform_lookup_subject','',true);
  IF existing_user IS NOT NULL AND existing_status<>'ACTIVE'
  THEN RAISE object_not_in_prerequisite_state USING MESSAGE='This login is disabled'; END IF;
  -- (After the disabled check.) A platform administrator runs the product and must not also administer a company.
  IF existing_user IS NOT NULL AND existing_is_platform THEN
   RAISE check_violation USING MESSAGE='A platform administrator cannot also be a company member';
  END IF;
 END IF;

 INSERT INTO public.tenants(id,code,name,status,deployment_type) VALUES(new_tenant,p_code,btrim(p_name),p_status,'SHARED');
 INSERT INTO public.organization_profiles(id,tenant_id,name,country,currency,time_zone)
  VALUES(gen_random_uuid(),new_tenant,btrim(p_name),p_country,p_currency,p_time_zone);

 -- Same deterministic id the existing fixtures use for the built-in role. It follows the permission catalog.
 admin_role:=md5(new_tenant::text||':hr-admin')::uuid;
 INSERT INTO public.roles(id,tenant_id,code,name,description,tracks_all_permissions)
  VALUES(admin_role,new_tenant,'HR_ADMIN','HR administrator','Built-in role for the company''s first administrator.',true);
 INSERT INTO public.role_permissions(tenant_id,role_id,permission_code)
  SELECT new_tenant,admin_role,pm.code FROM public.permissions pm;

 IF existing_user IS NULL THEN
  INSERT INTO public.user_accounts(id,issuer,subject,display_name,status)
   VALUES(new_user,v_issuer,btrim(p_admin_subject),btrim(p_admin_display_name),'ACTIVE');
 ELSE
  new_user:=existing_user;
 END IF;
 INSERT INTO public.tenant_memberships(id,tenant_id,user_id,status,access_scope)
  VALUES(new_membership,new_tenant,new_user,'ACTIVE','TENANT');
 INSERT INTO public.user_role_assignments(tenant_id,membership_id,role_id) VALUES(new_tenant,new_membership,admin_role);

 INSERT INTO public.platform_audit_logs(id,actor_user_id,actor_name,action,tenant_id,detail,correlation_id)
  VALUES(gen_random_uuid(),actor,actor_label,'platform.tenant.created',new_tenant,
   left(p_code||' ('||p_status||'), first administrator '||btrim(p_admin_display_name)
    ||CASE WHEN existing_user IS NOT NULL THEN ' (existing login)' ELSE '' END,500),p_correlation);
 RETURN new_tenant;
END;
$$;
REVOKE ALL ON FUNCTION platform_create_tenant(text,text,text,text,text,text,text,text,boolean,uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform_create_tenant(text,text,text,text,text,text,text,text,boolean,uuid) TO hrerp_app;
