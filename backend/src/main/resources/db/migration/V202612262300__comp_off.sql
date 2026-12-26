-- Step 2.6, rest of part 3: compensatory off. Each day earned has its own last day.

alter table leave_balance_lines drop constraint leave_balance_lines_kind_check;
-- EARNED: by approved work on a weekly off or holiday (line_date: the day worked). GIVEN: the same, entered by HR.
alter table leave_balance_lines add constraint leave_balance_lines_kind_check
    check (kind in ('CREDIT', 'TAKEN', 'RETURNED', 'OPENING', 'ADJUSTMENT', 'CASE', 'EARNED', 'GIVEN',
                    'CARRIED_OVER', 'ENCASHED', 'LAPSED', 'CARRIED', 'EXPIRED'));
alter table leave_balance_lines add column usable_until date;
alter table leave_balance_lines add constraint leave_balance_lines_until_check
    check ((kind in ('EARNED', 'GIVEN')) = (usable_until is not null));

-- A person is reminded once about the days that expire on a date.
create table leave_expiry_reminders (
    id            uuid        primary key,
    tenant_id     uuid        not null references tenants (id),
    employee_id   uuid        not null references employees (id),
    leave_type_id uuid        not null,
    last_day      date        not null,
    created_at    timestamptz not null,
    created_by    uuid,
    updated_at    timestamptz not null,
    updated_by    uuid,
    version       bigint      not null,
    unique (tenant_id, employee_id, leave_type_id, last_day),
    foreign key (tenant_id, leave_type_id) references leave_types (tenant_id, id)
);
alter table leave_expiry_reminders enable row level security;
alter table leave_expiry_reminders force row level security;
create policy leave_expiry_reminders_company on leave_expiry_reminders
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());
