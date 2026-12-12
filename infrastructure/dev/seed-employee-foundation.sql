-- Opt-in local development ONLY, after V2-V4. No employee or personal records are seeded.
-- Explicit HR grants apply only to the two named local fixture identities and fixture tenants.
INSERT INTO roles(id,tenant_id,code,name)
SELECT md5(id::text||':hr-admin')::uuid,id,'HR_ADMIN','HR administrator'
FROM tenants WHERE id IN ('10000000-0000-0000-0000-000000000001','10000000-0000-0000-0000-000000000002')
ON CONFLICT(tenant_id,code) DO NOTHING;
INSERT INTO role_permissions(tenant_id,role_id,permission_code)
SELECT r.tenant_id,r.id,p.code FROM roles r CROSS JOIN permissions p
WHERE r.code='HR_ADMIN' AND r.tenant_id IN ('10000000-0000-0000-0000-000000000001','10000000-0000-0000-0000-000000000002')
AND (p.module IN ('organization','employee') OR p.code IN ('configuration.manage','access.view','access.manage'))
ON CONFLICT DO NOTHING;
INSERT INTO user_role_assignments(tenant_id,membership_id,role_id)
SELECT m.tenant_id,m.id,r.id FROM tenant_memberships m JOIN roles r ON r.tenant_id=m.tenant_id AND r.code='HR_ADMIN'
WHERE m.user_id IN ('20000000-0000-0000-0000-000000000001','20000000-0000-0000-0000-000000000002')
AND m.tenant_id IN ('10000000-0000-0000-0000-000000000001','10000000-0000-0000-0000-000000000002')
ON CONFLICT DO NOTHING;

INSERT INTO legal_entities(id,tenant_id,code,name)
SELECT md5(id::text||':legal')::uuid,id,'PRIMARY','Primary legal entity' FROM tenants
WHERE id IN ('10000000-0000-0000-0000-000000000001','10000000-0000-0000-0000-000000000002') ON CONFLICT DO NOTHING;
INSERT INTO branches(id,tenant_id,code,name,legal_entity_id)
SELECT md5(tenant_id::text||':branch')::uuid,tenant_id,'MAIN','Main branch',id FROM legal_entities WHERE code='PRIMARY'
AND tenant_id IN ('10000000-0000-0000-0000-000000000001','10000000-0000-0000-0000-000000000002') ON CONFLICT DO NOTHING;
INSERT INTO departments(id,tenant_id,code,name)
SELECT md5(id::text||':department')::uuid,id,'OPERATIONS','Operations' FROM tenants
WHERE id IN ('10000000-0000-0000-0000-000000000001','10000000-0000-0000-0000-000000000002') ON CONFLICT DO NOTHING;
INSERT INTO designations(id,tenant_id,code,name)
SELECT md5(id::text||':designation')::uuid,id,'ASSOCIATE','Associate' FROM tenants
WHERE id IN ('10000000-0000-0000-0000-000000000001','10000000-0000-0000-0000-000000000002') ON CONFLICT DO NOTHING;
INSERT INTO work_locations(id,tenant_id,code,name,branch_id)
SELECT md5(tenant_id::text||':location')::uuid,tenant_id,'OFFICE','Main office',id FROM branches WHERE code='MAIN'
AND tenant_id IN ('10000000-0000-0000-0000-000000000001','10000000-0000-0000-0000-000000000002') ON CONFLICT DO NOTHING;
INSERT INTO employment_types(id,tenant_id,code,name)
SELECT md5(id::text||':permanent')::uuid,id,'PERMANENT','Permanent' FROM tenants
WHERE id IN ('10000000-0000-0000-0000-000000000001','10000000-0000-0000-0000-000000000002') ON CONFLICT DO NOTHING;
INSERT INTO employee_categories(id,tenant_id,code,name)
SELECT md5(id::text||':category')::uuid,id,'GENERAL','General' FROM tenants
WHERE id IN ('10000000-0000-0000-0000-000000000001','10000000-0000-0000-0000-000000000002') ON CONFLICT DO NOTHING;
