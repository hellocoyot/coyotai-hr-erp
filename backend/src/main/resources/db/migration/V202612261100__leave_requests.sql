-- Step 2.6, part 1: asking for leave, cancelling it, and the lines behind each balance.

create table leave_requests (
    id                  uuid         primary key,
    tenant_id           uuid         not null references tenants (id),
    employee_id         uuid         not null references employees (id),
    leave_type_id       uuid         not null,
    from_date           date         not null,
    to_date             date         not null,
    -- Which half: FIRST or SECOND on a single day; over several days the first may start at noon, the last end at noon.
    from_part           varchar(10)  not null check (from_part in ('FULL', 'FIRST', 'SECOND')),
    to_part             varchar(10)  not null check (to_part in ('FULL', 'FIRST', 'SECOND')),
    reason              varchar(500) not null,
    status              varchar(20)  not null check (status in ('OPEN', 'APPROVED', 'REJECTED', 'WITHDRAWN', 'CANCELLED')),
    approval_request_id uuid,
    document_needed     boolean      not null default false,
    document_file_id    uuid,
    decided_at          timestamptz,
    decided_by          uuid,
    created_at          timestamptz  not null,
    created_by          uuid,
    updated_at          timestamptz  not null,
    updated_by          uuid,
    version             bigint       not null,
    check (to_date >= from_date),
    unique (tenant_id, id),
    foreign key (tenant_id, leave_type_id) references leave_types (tenant_id, id)
);
create index leave_requests_person on leave_requests (tenant_id, employee_id, from_date);
create index leave_requests_approval on leave_requests (tenant_id, approval_request_id) where approval_request_id is not null;

-- Every date of a request with what it takes from the balance (0 on a day off that does not count). A gap day lies
-- between this request and another of the same kind, and counts because the kind counts days off.
create table leave_request_days (
    id          uuid         primary key,
    tenant_id   uuid         not null references tenants (id),
    request_id  uuid         not null,
    employee_id uuid         not null references employees (id),
    leave_date  date         not null,
    part        varchar(10)  not null check (part in ('FULL', 'FIRST', 'SECOND')),
    days        numeric(2,1) not null check (days in (0, 0.5, 1)),
    offs_count  boolean      not null,
    gap         boolean      not null default false,
    cancelled   boolean      not null default false,
    created_at  timestamptz  not null,
    created_by  uuid,
    updated_at  timestamptz  not null,
    updated_by  uuid,
    version     bigint       not null,
    unique (tenant_id, request_id, leave_date),
    foreign key (tenant_id, request_id) references leave_requests (tenant_id, id)
);
create index leave_request_days_person on leave_request_days (tenant_id, employee_id, leave_date);
create index leave_request_days_date on leave_request_days (tenant_id, leave_date);

-- A wish to cancel days of an approved leave that has begun; the reporting manager decides.
create table leave_cancellations (
    id                  uuid         primary key,
    tenant_id           uuid         not null references tenants (id),
    request_id          uuid         not null,
    employee_id         uuid         not null references employees (id),
    from_date           date         not null,
    to_date             date         not null,
    reason              varchar(500) not null,
    status              varchar(20)  not null check (status in ('OPEN', 'APPROVED', 'REJECTED', 'WITHDRAWN')),
    approval_request_id uuid,
    created_at          timestamptz  not null,
    created_by          uuid,
    updated_at          timestamptz  not null,
    updated_by          uuid,
    version             bigint       not null,
    check (to_date >= from_date),
    foreign key (tenant_id, request_id) references leave_requests (tenant_id, id)
);
create index leave_cancellations_request on leave_cancellations (tenant_id, request_id);
create index leave_cancellations_approval on leave_cancellations (tenant_id, approval_request_id)
    where approval_request_id is not null;

-- What a balance is made of. Lines are only added, never changed: the balance is their sum.
create table leave_balance_lines (
    id            uuid         primary key,
    tenant_id     uuid         not null references tenants (id),
    employee_id   uuid         not null references employees (id),
    leave_type_id uuid         not null,
    year_start    date         not null,
    line_date     date         not null,
    kind          varchar(20)  not null check (kind in ('CREDIT', 'TAKEN', 'RETURNED')),
    days          numeric(5,1) not null check (days <> 0),
    request_id    uuid,
    created_at    timestamptz  not null,
    created_by    uuid,
    updated_at    timestamptz  not null,
    updated_by    uuid,
    version       bigint       not null,
    foreign key (tenant_id, leave_type_id) references leave_types (tenant_id, id),
    foreign key (tenant_id, request_id) references leave_requests (tenant_id, id)
);
create index leave_balance_lines_person on leave_balance_lines (tenant_id, employee_id, leave_type_id, year_start);
create index leave_balance_lines_request on leave_balance_lines (tenant_id, request_id) where request_id is not null;
revoke update, delete on leave_balance_lines from hr_app;

do $$
declare t text;
begin
    foreach t in array array['leave_requests', 'leave_request_days', 'leave_cancellations', 'leave_balance_lines']
    loop
        execute format('alter table %I enable row level security', t);
        execute format('alter table %I force row level security', t);
        execute format('create policy %I on %I using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id())',
                       t || '_company', t);
    end loop;
end $$;

-- Leave on a day of attendance. A day may have both, for example half a day of each.
alter table attendance_days drop constraint attendance_days_status_check;
alter table attendance_days add constraint attendance_days_status_check
    check (status in ('PRESENT', 'HALF_DAY', 'ABSENT', 'WEEKLY_OFF', 'HOLIDAY', 'MISSING_PUNCH', 'NO_SHIFT',
                      'NOT_EMPLOYED', 'IN_PROGRESS', 'ON_LEAVE', 'UNPAID_LEAVE'));
alter table attendance_days
    add column paid_leave_days   numeric(2,1) not null default 0,
    add column unpaid_leave_days numeric(2,1) not null default 0;
