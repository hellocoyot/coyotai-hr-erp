-- The directory definer uses only the bounded migration-role policies. Keeping
-- runtime identity policies on the runtime role prevents recursive policy expansion
-- through account -> membership -> account while preserving fail-closed runtime RLS.
ALTER POLICY own_identity ON user_accounts TO hrerp_app;
ALTER POLICY own_memberships ON tenant_memberships TO hrerp_app;
