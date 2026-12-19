-- The starting types never reached companies that already existed: the company list is hidden by row security
-- while a migration runs. Add them now (the same way as the organization migration), only where a company has none.
alter table tenants no force row level security;
alter table document_types no force row level security;
insert into document_types (id, tenant_id, name, has_expiry, confidential, sort_order, created_at, updated_at, version)
select uuidv7(), t.id, d.name, d.has_expiry, d.confidential, d.sort_order, now(), now(), 0
from tenants t
cross join (values
    ('Qualification certificates', true, false, 1),
    ('Identity documents', true, false, 2),
    ('Address proof', false, false, 3),
    ('Employment agreements', true, false, 4),
    ('Appointment letters', false, false, 5),
    ('Promotion letters', false, false, 6),
    ('Salary revision letters', false, false, 7),
    ('Warning letters', false, true, 8),
    ('Experience certificates', false, false, 9),
    ('Relieving letters', false, false, 10),
    ('Resignation letters', false, true, 11),
    ('Performance evaluation records', false, true, 12),
    ('Background verification records', true, true, 13),
    ('Employee policy acknowledgements', false, false, 14)
) as d (name, has_expiry, confidential, sort_order)
where not exists (select 1 from document_types x where x.tenant_id = t.id);
alter table document_types force row level security;
alter table tenants force row level security;
