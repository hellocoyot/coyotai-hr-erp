-- Step 2.6, part 3: the end of a leave year. Unused days are carried, paid out or lapse.

alter table leave_balance_lines drop constraint leave_balance_lines_kind_check;
-- In the year that closes: CARRIED_OVER, ENCASHED, LAPSED. In the next year: CARRIED, and EXPIRED for carried days not used in time.
alter table leave_balance_lines add constraint leave_balance_lines_kind_check
    check (kind in ('CREDIT', 'TAKEN', 'RETURNED', 'OPENING', 'ADJUSTMENT', 'CASE',
                    'CARRIED_OVER', 'ENCASHED', 'LAPSED', 'CARRIED', 'EXPIRED'));

-- A person's wish, entered by HR, to have days paid out at the end of a leave year.
create table leave_payouts (
    id            uuid         primary key,
    tenant_id     uuid         not null references tenants (id),
    employee_id   uuid         not null references employees (id),
    leave_type_id uuid         not null,
    year_start    date         not null,
    days          numeric(5,1) not null check (days > 0),
    active        boolean      not null default true,
    created_at    timestamptz  not null,
    created_by    uuid,
    updated_at    timestamptz  not null,
    updated_by    uuid,
    version       bigint       not null,
    unique (tenant_id, employee_id, leave_type_id, year_start),
    foreign key (tenant_id, leave_type_id) references leave_types (tenant_id, id)
);
alter table leave_payouts enable row level security;
alter table leave_payouts force row level security;
create policy leave_payouts_company on leave_payouts
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());
