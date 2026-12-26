-- The head of a department, for the approval step "The department head".
alter table departments add column head_employee_id uuid references employees (id);
create index departments_head on departments (tenant_id, head_employee_id);

-- A company's standard steps for a kind of request stand at position 0. Rows after it are the different steps for some
-- branches, departments or kinds (for example kinds of leave), tried in order; an empty list means all.
alter table approval_chains drop constraint approval_chains_tenant_id_type_key;
alter table approval_chains
    add column position       integer not null default 0 check (position >= 0),
    add column branch_ids     text    not null default '',
    add column department_ids text    not null default '',
    add column kind_ids       text    not null default '';
create unique index approval_chains_standard on approval_chains (tenant_id, type) where position = 0;
create index approval_chains_type on approval_chains (tenant_id, type, position);
