-- Step 2.2: punching in and out. The punch records themselves, the punching rules of each branch, and the people who
-- are exempt from the GPS check (field staff).

-- One punch. Punches are never edited or deleted: a wrong punch is cancelled (by HR, with a reason) and stays listed.
-- The time is the server's time (never the phone's). business_date is the day it counts for, worked out in the
-- branch's time zone. location_id is the branch the person worked at on that day.
create table punches (
    id            uuid         primary key,
    tenant_id     uuid         not null references tenants (id),
    employee_id   uuid         not null references employees (id),
    location_id   uuid         not null,
    kind          varchar(3)   not null check (kind in ('IN', 'OUT')),
    punched_at    timestamptz  not null,
    business_date date         not null,
    source        varchar(10)  not null check (source in ('PHONE', 'COMPUTER', 'HR', 'MACHINE')),
    latitude      numeric(9, 6),
    longitude     numeric(9, 6),
    accuracy_m    numeric(8, 1),
    distance_m    integer,
    reason        varchar(500),
    cancelled     boolean      not null default false,
    cancelled_at  timestamptz,
    cancelled_by  uuid,
    cancel_reason varchar(500),
    created_at    timestamptz  not null,
    created_by    uuid,
    updated_at    timestamptz  not null,
    updated_by    uuid,
    version       bigint       not null,
    foreign key (tenant_id, location_id) references locations (tenant_id, id),
    check ((latitude is null) = (longitude is null)),
    check (source <> 'HR' or reason is not null),
    check (not cancelled or (cancelled_at is not null and cancel_reason is not null))
);
create index punches_person_day on punches (tenant_id, employee_id, business_date, punched_at);
create index punches_day on punches (tenant_id, business_date, punched_at);
create index punches_branch_day on punches (tenant_id, location_id, business_date);

-- What a branch asks for when someone punches. No row means: no GPS check, computers allowed from anywhere.
-- office_networks is a list of internet addresses or ranges (for example 203.0.113.7 or 203.0.113.0/24), one per line;
-- empty means a computer may punch from anywhere.
create table punch_rules (
    id               uuid        primary key,
    tenant_id        uuid        not null references tenants (id),
    location_id      uuid        not null,
    gps_required     boolean     not null default false,
    computer_allowed boolean     not null default true,
    office_networks  text        not null default '',
    created_at       timestamptz not null,
    created_by       uuid,
    updated_at       timestamptz not null,
    updated_by       uuid,
    version          bigint      not null,
    unique (tenant_id, location_id),
    foreign key (tenant_id, location_id) references locations (tenant_id, id)
);

-- A person who may punch from anywhere even where the branch needs GPS (field staff).
create table punch_exemptions (
    id          uuid        primary key,
    tenant_id   uuid        not null references tenants (id),
    employee_id uuid        not null references employees (id),
    created_at  timestamptz not null,
    created_by  uuid,
    updated_at  timestamptz not null,
    updated_by  uuid,
    version     bigint      not null,
    unique (tenant_id, employee_id)
);

do $$
declare t text;
begin
    foreach t in array array['punches', 'punch_rules', 'punch_exemptions']
    loop
        execute format('alter table %I enable row level security', t);
        execute format('alter table %I force row level security', t);
        execute format('create policy %I on %I using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id())',
                       t || '_company', t);
    end loop;
end $$;
