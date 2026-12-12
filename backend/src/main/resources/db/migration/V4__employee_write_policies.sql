-- Personal/assignment actions update the public record's optimistic version too.
DROP POLICY employees_update ON employees;
CREATE POLICY employees_update ON employees FOR UPDATE USING(
 has_permission(tenant_id,'employee.profile.update') OR has_permission(tenant_id,'employee.personal.update')
 OR has_permission(tenant_id,'employee.employment.update') OR has_permission(tenant_id,'employee.profile.deactivate')
) WITH CHECK(authenticated_tenant(tenant_id));
CREATE POLICY employee_addresses_delete ON employee_addresses FOR DELETE USING(has_permission(tenant_id,'employee.personal.update'));
CREATE POLICY employee_emergency_contacts_delete ON employee_emergency_contacts FOR DELETE USING(has_permission(tenant_id,'employee.personal.update'));
GRANT DELETE ON employee_addresses,employee_emergency_contacts TO hrerp_app;
