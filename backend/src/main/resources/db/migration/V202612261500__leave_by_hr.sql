-- Step 2.6, part 2: HR enters leave, opening balances, adjustments, and the days of a maternity or paternity case.

alter table leave_balance_lines drop constraint leave_balance_lines_kind_check;
alter table leave_balance_lines add constraint leave_balance_lines_kind_check
    check (kind in ('CREDIT', 'TAKEN', 'RETURNED', 'OPENING', 'ADJUSTMENT', 'CASE'));
-- Why HR changed the balance.
alter table leave_balance_lines add column note varchar(500);

-- Leave that HR entered is approved at once. limits_broken: the rules of the policy it went past, as codes.
alter table leave_requests
    add column entered_by_hr boolean      not null default false,
    add column limits_broken varchar(200);

-- What a person had left at the end of a day, when the company began to use the app. Credits up to that day are part of it.
create table leave_openings (
    id            uuid         primary key,
    tenant_id     uuid         not null references tenants (id),
    employee_id   uuid         not null references employees (id),
    leave_type_id uuid         not null,
    opening_date  date         not null,
    days          numeric(5,1) not null,
    active        boolean      not null default true,
    created_at    timestamptz  not null,
    created_by    uuid,
    updated_at    timestamptz  not null,
    updated_by    uuid,
    version       bigint       not null,
    unique (tenant_id, employee_id, leave_type_id),
    foreign key (tenant_id, leave_type_id) references leave_types (tenant_id, id)
);
alter table leave_openings enable row level security;
alter table leave_openings force row level security;
create policy leave_openings_company on leave_openings
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());
