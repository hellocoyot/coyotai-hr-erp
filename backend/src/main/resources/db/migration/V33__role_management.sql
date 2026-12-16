-- Phase 0 role management: users holding access.manage can create and edit roles and
-- choose their permissions. V2 left the runtime account read-only on role tables, so the
-- write rights below are the only way roles change at runtime. Every write is still
-- limited to the verified tenant and to callers holding access.manage (RLS WITH CHECK).

ALTER TABLE roles
 ADD COLUMN description varchar(500),
 ADD COLUMN version bigint NOT NULL DEFAULT 0,
 ADD COLUMN created_at timestamptz NOT NULL DEFAULT now(),
 ADD COLUMN updated_at timestamptz NOT NULL DEFAULT now();

CREATE POLICY roles_insert ON roles FOR INSERT
 WITH CHECK(has_permission(tenant_id,'access.manage'));
CREATE POLICY roles_update ON roles FOR UPDATE
 USING(has_permission(tenant_id,'access.manage'))
 WITH CHECK(has_permission(tenant_id,'access.manage'));
GRANT INSERT,UPDATE ON roles TO hrerp_app;

-- Permissions of a role are replaced by deleting and inserting rows; roles are never deleted.
CREATE POLICY role_permissions_insert ON role_permissions FOR INSERT
 WITH CHECK(has_permission(tenant_id,'access.manage'));
CREATE POLICY role_permissions_delete ON role_permissions FOR DELETE
 USING(has_permission(tenant_id,'access.manage'));
GRANT INSERT,DELETE ON role_permissions TO hrerp_app;

-- The runtime account can only see its own membership row, so these two narrow
-- SECURITY DEFINER functions return only counts, bounded to the verified transaction tenant.
CREATE FUNCTION access_role_holder_counts(selected_tenant uuid)
RETURNS TABLE(role_id uuid,holders integer)
LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path=pg_catalog,public AS $$
BEGIN
 IF selected_tenant IS DISTINCT FROM nullif(current_setting('app.tenant_id',true),'')::uuid
 THEN RAISE insufficient_privilege USING MESSAGE='Role directory access denied'; END IF;
 RETURN QUERY SELECT a.role_id,count(DISTINCT m.id)::integer
  FROM public.user_role_assignments a
  JOIN public.tenant_memberships m ON m.tenant_id=a.tenant_id AND m.id=a.membership_id
  JOIN public.user_accounts u ON u.id=m.user_id
  WHERE a.tenant_id=selected_tenant AND m.status='ACTIVE' AND u.status='ACTIVE'
  GROUP BY a.role_id;
END;
$$;
REVOKE ALL ON FUNCTION access_role_holder_counts(uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION access_role_holder_counts(uuid) TO hrerp_app;

CREATE FUNCTION active_access_manager_count(selected_tenant uuid)
RETURNS integer
LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path=pg_catalog,public AS $$
BEGIN
 IF selected_tenant IS DISTINCT FROM nullif(current_setting('app.tenant_id',true),'')::uuid
 THEN RAISE insufficient_privilege USING MESSAGE='Role directory access denied'; END IF;
 RETURN (SELECT count(DISTINCT m.id)::integer
  FROM public.user_role_assignments a
  JOIN public.tenant_memberships m ON m.tenant_id=a.tenant_id AND m.id=a.membership_id
  JOIN public.user_accounts u ON u.id=m.user_id
  JOIN public.roles r ON r.tenant_id=a.tenant_id AND r.id=a.role_id AND r.status='ACTIVE'
  JOIN public.role_permissions p ON p.tenant_id=r.tenant_id AND p.role_id=r.id
  WHERE a.tenant_id=selected_tenant AND m.status='ACTIVE' AND u.status='ACTIVE'
   AND p.permission_code='access.manage');
END;
$$;
REVOKE ALL ON FUNCTION active_access_manager_count(uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION active_access_manager_count(uuid) TO hrerp_app;
