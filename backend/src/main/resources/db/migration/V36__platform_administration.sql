-- Phase 0: platform administration and client (company) provisioning.
--
-- A platform administrator runs the product, not a company. They are NOT a member of the companies they
-- create and can never read a company's employees or records. They can only: list companies, create a
-- company with its first administrator, rename it, and set it ACTIVE / TRIAL / SUSPENDED.
--
-- Rights come only from the platform_admins table. Nothing in the sign-in token grants them, and the runtime
-- account cannot write the table: the first platform administrator is added by the operator with SQL
-- (see docs/OPERATIONS.md). Every write goes through the SECURITY DEFINER functions below, which refuse
-- unless the verified caller is an active platform administrator, and every write leaves a row in
-- platform_audit_logs (append-only: no update or delete policy exists for anyone).

ALTER TABLE tenants ADD COLUMN version bigint NOT NULL DEFAULT 0;

CREATE TABLE platform_admins(
 user_id uuid PRIMARY KEY REFERENCES user_accounts(id),
 status varchar(10) NOT NULL DEFAULT 'ACTIVE' CHECK(status IN('ACTIVE','DISABLED')),
 created_at timestamptz NOT NULL DEFAULT now()
);
ALTER TABLE platform_admins ENABLE ROW LEVEL SECURITY;
ALTER TABLE platform_admins FORCE ROW LEVEL SECURITY;
-- user_accounts is itself limited to the verified caller's own row, so this shows only the caller's own entry.
CREATE POLICY own_platform_admin ON platform_admins FOR SELECT USING(user_id IN(SELECT id FROM user_accounts));

CREATE TABLE platform_audit_logs(
 id uuid PRIMARY KEY,
 actor_user_id uuid NOT NULL REFERENCES user_accounts(id),
 actor_name varchar(200) NOT NULL,
 action varchar(100) NOT NULL,
 tenant_id uuid REFERENCES tenants(id),
 detail varchar(500),
 correlation_id uuid NOT NULL,
 occurred_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX platform_audit_tenant_time_idx ON platform_audit_logs(tenant_id,occurred_at DESC);
ALTER TABLE platform_audit_logs ENABLE ROW LEVEL SECURITY;
ALTER TABLE platform_audit_logs FORCE ROW LEVEL SECURITY;

-- The verified caller as a platform administrator: their user id, or NULL. Everything below builds on this.
CREATE FUNCTION platform_actor() RETURNS uuid
LANGUAGE sql STABLE SECURITY DEFINER SET search_path=pg_catalog,public AS $$
 SELECT a.user_id FROM public.platform_admins a JOIN public.user_accounts u ON u.id=a.user_id
 WHERE a.status='ACTIVE' AND u.status='ACTIVE'
  AND u.issuer=nullif(current_setting('app.issuer',true),'') AND u.subject=nullif(current_setting('app.subject',true),'')
$$;
REVOKE ALL ON FUNCTION platform_actor() FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform_actor() TO hrerp_app;

CREATE FUNCTION platform_is_admin() RETURNS boolean
LANGUAGE sql STABLE SECURITY DEFINER SET search_path=pg_catalog,public AS $$ SELECT public.platform_actor() IS NOT NULL $$;
REVOKE ALL ON FUNCTION platform_is_admin() FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform_is_admin() TO hrerp_app;

-- The functions below run as the migration login. Row-level security is forced on every table they touch, so
-- that login gets explicit policies. Each one needs a verified platform administrator, so they are inert for
-- any other caller and for the runtime account (the policies are limited to hrerp_migrator).
-- V10 limited the own-account policy to the runtime login, so the functions need to see the verified caller's own
-- account row to check platform_admins. Only that one row, taken from the verified transaction settings. This policy
-- must not call platform_is_admin(): that function reads this table.
CREATE POLICY platform_caller_account_read ON user_accounts FOR SELECT TO hrerp_migrator
 USING(issuer=nullif(current_setting('app.issuer',true),'') AND subject=nullif(current_setting('app.subject',true),''));
-- Reading all memberships is deliberately NOT granted here: it would loop with the V7 directory policy, and the
-- platform has no need to list who belongs to a company.
CREATE POLICY platform_tenants_read ON tenants FOR SELECT TO hrerp_migrator USING(platform_is_admin());
CREATE POLICY platform_tenants_insert ON tenants FOR INSERT TO hrerp_migrator WITH CHECK(platform_is_admin());
CREATE POLICY platform_tenants_update ON tenants FOR UPDATE TO hrerp_migrator USING(platform_is_admin()) WITH CHECK(platform_is_admin());
CREATE POLICY platform_memberships_insert ON tenant_memberships FOR INSERT TO hrerp_migrator WITH CHECK(platform_is_admin());
CREATE POLICY platform_accounts_insert ON user_accounts FOR INSERT TO hrerp_migrator WITH CHECK(platform_is_admin());
CREATE POLICY platform_profiles_read ON organization_profiles FOR SELECT TO hrerp_migrator USING(platform_is_admin());
CREATE POLICY platform_profiles_insert ON organization_profiles FOR INSERT TO hrerp_migrator WITH CHECK(platform_is_admin());
CREATE POLICY platform_roles_insert ON roles FOR INSERT TO hrerp_migrator WITH CHECK(platform_is_admin());
CREATE POLICY platform_role_permissions_insert ON role_permissions FOR INSERT TO hrerp_migrator WITH CHECK(platform_is_admin());
CREATE POLICY platform_assignments_insert ON user_role_assignments FOR INSERT TO hrerp_migrator WITH CHECK(platform_is_admin());
CREATE POLICY platform_audit_read ON platform_audit_logs FOR SELECT TO hrerp_migrator USING(platform_is_admin());
CREATE POLICY platform_audit_insert ON platform_audit_logs FOR INSERT TO hrerp_migrator WITH CHECK(platform_is_admin());

-- Lists the companies (or one company) with figures the platform needs. No personal or HR data.
CREATE FUNCTION platform_tenants(p_id uuid DEFAULT NULL)
RETURNS TABLE(id uuid,code text,name text,status text,deployment_type text,version bigint,created_at timestamptz,
 updated_at timestamptz,country text,currency text,time_zone text)
LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path=pg_catalog,public AS $$
BEGIN
 IF public.platform_actor() IS NULL THEN RAISE insufficient_privilege USING MESSAGE='Platform access denied'; END IF;
 RETURN QUERY
  SELECT t.id,t.code::text,t.name::text,t.status::text,t.deployment_type::text,t.version,t.created_at,t.updated_at,
   p.country::text,p.currency::text,p.time_zone::text
  FROM public.tenants t LEFT JOIN public.organization_profiles p ON p.tenant_id=t.id
  WHERE p_id IS NULL OR t.id=p_id
  ORDER BY t.name,t.code;
END;
$$;
REVOKE ALL ON FUNCTION platform_tenants(uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform_tenants(uuid) TO hrerp_app;

-- Creates a company, its profile, the built-in HR_ADMIN role holding every permission that exists, and the
-- first administrator (a login already created in the sign-in system, identified by its subject) as an active
-- whole-company member with that role. All or nothing. Deployment type is always SHARED: a dedicated
-- deployment is separate infrastructure that this function cannot create.
CREATE FUNCTION platform_create_tenant(p_code text,p_name text,p_status text,p_country text,p_currency text,
 p_time_zone text,p_admin_subject text,p_admin_display_name text,p_correlation uuid)
RETURNS uuid
LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path=pg_catalog,public AS $$
DECLARE
 actor uuid:=public.platform_actor();
 actor_label text;
 new_tenant uuid:=gen_random_uuid();
 new_user uuid:=gen_random_uuid();
 new_membership uuid:=gen_random_uuid();
 admin_role uuid;
BEGIN
 IF actor IS NULL THEN RAISE insufficient_privilege USING MESSAGE='Platform access denied'; END IF;
 IF p_status NOT IN('TRIAL','ACTIVE') OR p_country !~ '^[A-Z]{2}$' OR p_currency !~ '^[A-Z]{3}$'
  OR coalesce(btrim(p_name),'')='' OR coalesce(btrim(p_admin_subject),'')='' OR coalesce(btrim(p_admin_display_name),'')=''
  OR NOT EXISTS(SELECT 1 FROM pg_catalog.pg_timezone_names z WHERE z.name=p_time_zone)
 THEN RAISE invalid_parameter_value USING MESSAGE='Invalid company details'; END IF;
 SELECT u.display_name INTO actor_label FROM public.user_accounts u WHERE u.id=actor;

 INSERT INTO public.tenants(id,code,name,status,deployment_type) VALUES(new_tenant,p_code,btrim(p_name),p_status,'SHARED');
 INSERT INTO public.organization_profiles(id,tenant_id,name,country,currency,time_zone)
  VALUES(gen_random_uuid(),new_tenant,btrim(p_name),p_country,p_currency,p_time_zone);

 -- Same deterministic id the existing fixtures use for the built-in role.
 admin_role:=md5(new_tenant::text||':hr-admin')::uuid;
 INSERT INTO public.roles(id,tenant_id,code,name,description)
  VALUES(admin_role,new_tenant,'HR_ADMIN','HR administrator','Built-in role for the company''s first administrator.');
 INSERT INTO public.role_permissions(tenant_id,role_id,permission_code)
  SELECT new_tenant,admin_role,pm.code FROM public.permissions pm;

 -- The first administrator uses the same sign-in system (issuer) as the platform administrator who creates it.
 INSERT INTO public.user_accounts(id,issuer,subject,display_name,status)
  VALUES(new_user,current_setting('app.issuer',true),btrim(p_admin_subject),btrim(p_admin_display_name),'ACTIVE');
 INSERT INTO public.tenant_memberships(id,tenant_id,user_id,status,access_scope)
  VALUES(new_membership,new_tenant,new_user,'ACTIVE','TENANT');
 INSERT INTO public.user_role_assignments(tenant_id,membership_id,role_id) VALUES(new_tenant,new_membership,admin_role);

 INSERT INTO public.platform_audit_logs(id,actor_user_id,actor_name,action,tenant_id,detail,correlation_id)
  VALUES(gen_random_uuid(),actor,actor_label,'platform.tenant.created',new_tenant,
   left(p_code||' ('||p_status||'), first administrator '||btrim(p_admin_display_name),500),p_correlation);
 RETURN new_tenant;
END;
$$;
REVOKE ALL ON FUNCTION platform_create_tenant(text,text,text,text,text,text,text,text,uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform_create_tenant(text,text,text,text,text,text,text,text,uuid) TO hrerp_app;

-- Renames a company and/or sets its status. Returns the new version, or NULL when the caller's version is old.
-- Suspending needs a reason. People of a suspended company are refused on their next request (the existing
-- row-level security and TenantTransactions checks already do this); nothing is deleted.
CREATE FUNCTION platform_update_tenant(p_id uuid,p_name text,p_status text,p_reason text,p_version bigint,p_correlation uuid)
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
 THEN RAISE invalid_parameter_value USING MESSAGE='Invalid company details'; END IF;
 SELECT * INTO current_row FROM public.tenants t WHERE t.id=p_id FOR UPDATE;
 IF NOT FOUND THEN RAISE no_data_found USING MESSAGE='Company not found'; END IF;
 IF current_row.version<>p_version THEN RETURN NULL; END IF;
 IF current_row.name=new_name AND current_row.status=p_status THEN RETURN current_row.version; END IF;
 IF p_status='SUSPENDED' AND current_row.status<>'SUSPENDED' AND new_reason IS NULL
 THEN RAISE invalid_parameter_value USING MESSAGE='A reason is required to suspend a company'; END IF;
 SELECT u.display_name INTO actor_label FROM public.user_accounts u WHERE u.id=actor;
 UPDATE public.tenants SET name=new_name,status=p_status,version=version+1,updated_at=now() WHERE id=p_id;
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
 RETURN current_row.version+1;
END;
$$;
REVOKE ALL ON FUNCTION platform_update_tenant(uuid,text,text,text,bigint,uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform_update_tenant(uuid,text,text,text,bigint,uuid) TO hrerp_app;

CREATE FUNCTION platform_tenant_history(p_id uuid,p_limit integer DEFAULT 50)
RETURNS TABLE(action text,detail text,actor_name text,occurred_at timestamptz)
LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path=pg_catalog,public AS $$
BEGIN
 IF public.platform_actor() IS NULL THEN RAISE insufficient_privilege USING MESSAGE='Platform access denied'; END IF;
 RETURN QUERY SELECT l.action::text,l.detail::text,l.actor_name::text,l.occurred_at
  FROM public.platform_audit_logs l WHERE l.tenant_id=p_id ORDER BY l.occurred_at DESC,l.id LIMIT least(greatest(p_limit,1),200);
END;
$$;
REVOKE ALL ON FUNCTION platform_tenant_history(uuid,integer) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform_tenant_history(uuid,integer) TO hrerp_app;
