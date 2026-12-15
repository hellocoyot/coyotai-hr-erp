-- Phase 0: give roles to the people (memberships) of a company from a screen.
-- Until now user_role_assignments was read-only for the runtime account. Writes are
-- limited by row-level security to the verified tenant and to holders of access.manage.
CREATE POLICY user_role_assignments_insert ON user_role_assignments FOR INSERT
 WITH CHECK(has_permission(tenant_id,'access.manage'));
CREATE POLICY user_role_assignments_delete ON user_role_assignments FOR DELETE
 USING(has_permission(tenant_id,'access.manage'));
GRANT INSERT,DELETE ON user_role_assignments TO hrerp_app;

-- The runtime account can only see its own membership row, so a narrow SECURITY DEFINER
-- function lists the people of the verified transaction tenant (name and status only).
-- The caller's access.view right is checked by the service before this is called.
CREATE FUNCTION access_member_directory(selected_tenant uuid)
RETURNS TABLE(membership_id uuid,display_name varchar,status varchar,access_scope varchar)
LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path=pg_catalog,public AS $$
BEGIN
 IF selected_tenant IS DISTINCT FROM nullif(current_setting('app.tenant_id',true),'')::uuid
 THEN RAISE insufficient_privilege USING MESSAGE='Member directory access denied'; END IF;
 RETURN QUERY SELECT m.id,u.display_name,
   (CASE WHEN m.status='ACTIVE' AND u.status='ACTIVE' THEN 'ACTIVE' ELSE 'DISABLED' END)::varchar,
   m.access_scope
  FROM public.tenant_memberships m
  JOIN public.user_accounts u ON u.id=m.user_id
  WHERE m.tenant_id=selected_tenant
  ORDER BY u.display_name,m.id;
END;
$$;
REVOKE ALL ON FUNCTION access_member_directory(uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION access_member_directory(uuid) TO hrerp_app;
