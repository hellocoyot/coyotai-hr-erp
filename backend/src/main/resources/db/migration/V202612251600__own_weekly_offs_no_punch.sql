-- Working-time plan, gaps G1 and G2 (owner, 2026-12-25). Both count from a date, like a person's shift: one row per
-- start date, and the latest row up to a day is the one that day uses.

-- A person's own weekly offs. pattern: day:weeks:F or H, joined by ";" (day 1 Monday to 7 Sunday, weeks of the month
-- 1 to 5, F whole or H half), for example "3:1,2,3,4,5:F". Empty text: no weekly offs. Null: the branch's weekly offs.
create table employee_weekly_offs (
    id          uuid         primary key,
    tenant_id   uuid         not null references tenants (id),
    employee_id uuid         not null references employees (id),
    pattern     varchar(200),
    valid_from  date         not null,
    created_at  timestamptz  not null,
    created_by  uuid,
    updated_at  timestamptz  not null,
    updated_by  uuid,
    version     bigint       not null,
    unique (tenant_id, employee_id, valid_from)
);

-- Whether a person needs to punch. Nobody without a row is excused: the rule is that people punch.
create table employee_punching (
    id           uuid        primary key,
    tenant_id    uuid        not null references tenants (id),
    employee_id  uuid        not null references employees (id),
    punch_needed boolean     not null,
    valid_from   date        not null,
    created_at   timestamptz not null,
    created_by   uuid,
    updated_at   timestamptz not null,
    updated_by   uuid,
    version      bigint      not null,
    unique (tenant_id, employee_id, valid_from)
);

do $$
declare t text;
begin
    foreach t in array array['employee_weekly_offs', 'employee_punching']
    loop
        execute format('alter table %I enable row level security', t);
        execute format('alter table %I force row level security', t);
        execute format('create policy %I on %I using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id())',
                       t || '_company', t);
    end loop;
end $$;
