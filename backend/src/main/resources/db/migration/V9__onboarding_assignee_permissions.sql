CREATE FUNCTION authorized_membership_permissions(selected_tenant uuid,selected_membership uuid)
RETURNS TABLE(permission_code varchar)
LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path=pg_catalog,public AS $$
BEGIN
 IF NOT EXISTS(SELECT 1 FROM public.authorized_membership_directory(selected_tenant) d WHERE d.membership_id=selected_membership)
 THEN RAISE insufficient_privilege USING MESSAGE='Assignee access denied'; END IF;
 RETURN QUERY SELECT DISTINCT p.permission_code FROM public.user_role_assignments a
 JOIN public.roles r ON r.tenant_id=a.tenant_id AND r.id=a.role_id AND r.status='ACTIVE'
 JOIN public.role_permissions p ON p.tenant_id=r.tenant_id AND p.role_id=r.id
 WHERE a.tenant_id=selected_tenant AND a.membership_id=selected_membership;
END;
$$;
REVOKE ALL ON FUNCTION authorized_membership_permissions(uuid,uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION authorized_membership_permissions(uuid,uuid) TO hrerp_app;
