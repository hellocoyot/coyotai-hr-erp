-- Phase 0 follow-ups to platform administration (V36):
--  1. The built-in HR_ADMIN role of a company created by the platform keeps EVERY permission, including permissions
--     added by later migrations (opt-in per role through roles.tracks_all_permissions; the development fixture
--     companies are not opted in, so their deliberately limited roles are not widened).
--  2. A company's first administrator can be a person who already has a login (and possibly other companies).
--  3. The platform administrator can change a company's code.

-- ---- 1. HR_ADMIN follows the permission catalog
ALTER TABLE roles ADD COLUMN tracks_all_permissions boolean NOT NULL DEFAULT false;

-- The trigger below runs as the migration login, which row-level security also binds. These two policies let it see
-- and extend only the opted-in roles.
CREATE POLICY tracking_roles_read ON roles FOR SELECT TO hrerp_migrator USING(tracks_all_permissions);
CREATE POLICY tracking_role_permissions_insert ON role_permissions FOR INSERT TO hrerp_migrator
 WITH CHECK(EXISTS(SELECT 1 FROM public.roles r WHERE r.tenant_id=role_permissions.tenant_id
  AND r.id=role_permissions.role_id AND r.tracks_all_permissions));

CREATE FUNCTION grant_permission_to_tracking_roles() RETURNS trigger
LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path=pg_catalog,public AS $$
BEGIN
 INSERT INTO public.role_permissions(tenant_id,role_id,permission_code)
  SELECT r.tenant_id,r.id,NEW.code FROM public.roles r WHERE r.tracks_all_permissions
  ON CONFLICT DO NOTHING;
 RETURN NULL;
END;
$$;
REVOKE ALL ON FUNCTION grant_permission_to_tracking_roles() FROM PUBLIC;
CREATE TRIGGER permissions_grant_to_tracking_roles AFTER INSERT ON permissions
 FOR EACH ROW EXECUTE FUNCTION grant_permission_to_tracking_roles();

-- Opt in the HR_ADMIN roles that already hold every permission today (companies made by V36). Temporary policies,
-- removed again in this same migration, let the migration login read and flag them.
CREATE POLICY tmp_flag_roles ON roles FOR ALL TO hrerp_migrator USING(true) WITH CHECK(true);
CREATE POLICY tmp_flag_role_permissions ON role_permissions FOR SELECT TO hrerp_migrator USING(true);
UPDATE roles r SET tracks_all_permissions=true
 WHERE r.code='HR_ADMIN' AND NOT EXISTS(SELECT 1 FROM permissions p WHERE NOT EXISTS(
  SELECT 1 FROM role_permissions rp WHERE rp.tenant_id=r.tenant_id AND rp.role_id=r.id AND rp.permission_code=p.code));
DROP POLICY tmp_flag_roles ON roles;
DROP POLICY tmp_flag_role_permissions ON role_permissions;

-- ---- 2. an existing person as first administrator
-- Lets the creating function see exactly one account row: the one named by a transaction setting that the function
-- itself sets after it has verified the caller is a platform administrator.
CREATE POLICY platform_lookup_account ON user_accounts FOR SELECT TO hrerp_migrator
 USING(issuer=nullif(current_setting('app.issuer',true),'')
  AND subject=nullif(current_setting('app.platform_lookup_subject',true),''));

DROP FUNCTION platform_create_tenant(text,text,text,text,text,text,text,text,uuid);
CREATE FUNCTION platform_create_tenant(p_code text,p_name text,p_status text,p_country text,p_currency text,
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
  SELECT u.id,u.status INTO existing_user,existing_status FROM public.user_accounts u
   WHERE u.issuer=v_issuer AND u.subject=btrim(p_admin_subject);
  PERFORM set_config('app.platform_lookup_subject','',true);
  IF existing_user IS NOT NULL AND existing_status<>'ACTIVE'
  THEN RAISE object_not_in_prerequisite_state USING MESSAGE='This login is disabled'; END IF;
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

-- ---- 3. the company code can be changed
-- The code is only a label (nothing refers to it as a key), but it must stay unique and well formed.
DROP FUNCTION platform_update_tenant(uuid,text,text,text,bigint,uuid);
CREATE FUNCTION platform_update_tenant(p_id uuid,p_code text,p_name text,p_status text,p_reason text,p_version bigint,p_correlation uuid)
RETURNS bigint
LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path=pg_catalog,public AS $$
DECLARE
 actor uuid:=public.platform_actor();
 actor_label text;
 current_row public.tenants%ROWTYPE;
 new_name text:=btrim(p_name);
 new_reason text:=nullif(btrim(coalesce(p_reason,'')),'');
BEGIN
 IF actor IS NULL THEN RAISE insufficient_privilege USING MESSAGE='Platform access denied'; END IF;
 IF coalesce(new_name,'')='' OR p_status NOT IN('ACTIVE','TRIAL','SUSPENDED') OR length(coalesce(new_reason,''))>300
  OR coalesce(p_code,'') !~ '^[A-Z][A-Z0-9_]{1,39}$'
 THEN RAISE invalid_parameter_value USING MESSAGE='Invalid company details'; END IF;
 SELECT * INTO current_row FROM public.tenants t WHERE t.id=p_id FOR UPDATE;
 IF NOT FOUND THEN RAISE no_data_found USING MESSAGE='Company not found'; END IF;
 IF current_row.version<>p_version THEN RETURN NULL; END IF;
 IF current_row.name=new_name AND current_row.status=p_status AND current_row.code=p_code THEN RETURN current_row.version; END IF;
 IF p_status='SUSPENDED' AND current_row.status<>'SUSPENDED' AND new_reason IS NULL
 THEN RAISE invalid_parameter_value USING MESSAGE='A reason is required to suspend a company'; END IF;
 SELECT u.display_name INTO actor_label FROM public.user_accounts u WHERE u.id=actor;
 -- A clash with another company's code raises a unique violation, which the service reports.
 UPDATE public.tenants SET code=p_code,name=new_name,status=p_status,version=version+1,updated_at=now() WHERE id=p_id;
 IF current_row.status<>p_status THEN
  INSERT INTO public.platform_audit_logs(id,actor_user_id,actor_name,action,tenant_id,detail,correlation_id)
   VALUES(gen_random_uuid(),actor,actor_label,'platform.tenant.status_changed',p_id,
    left(current_row.status||' to '||p_status||coalesce(': '||new_reason,''),500),p_correlation);
 END IF;
 IF current_row.name<>new_name THEN
  INSERT INTO public.platform_audit_logs(id,actor_user_id,actor_name,action,tenant_id,detail,correlation_id)
   VALUES(gen_random_uuid(),actor,actor_label,'platform.tenant.renamed',p_id,
    left(current_row.name||' to '||new_name,500),p_correlation);
 END IF;
 IF current_row.code<>p_code THEN
  INSERT INTO public.platform_audit_logs(id,actor_user_id,actor_name,action,tenant_id,detail,correlation_id)
   VALUES(gen_random_uuid(),actor,actor_label,'platform.tenant.code_changed',p_id,
    left(current_row.code||' to '||p_code,500),p_correlation);
 END IF;
 RETURN current_row.version+1;
END;
$$;
REVOKE ALL ON FUNCTION platform_update_tenant(uuid,text,text,text,text,bigint,uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform_update_tenant(uuid,text,text,text,text,bigint,uuid) TO hrerp_app;
