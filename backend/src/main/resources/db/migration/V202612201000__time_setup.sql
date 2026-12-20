-- Step 2.1: time set-up. Shifts, who works which shift, a default shift per branch, holiday calendars and
-- holidays, which calendar a branch uses each year, and dates on the weekly-off pattern.

-- A shift. Times are the branch's local clock times. An end earlier than the start crosses midnight (the shift
-- belongs to the day it starts). A flexible shift has no fixed start: start and end are the earliest start and the
-- latest end of the window, and the full-day hours must be worked inside it.
create table shifts (
    id                 uuid         primary key,
    tenant_id          uuid         not null references tenants (id),
    name               varchar(100) not null,
    code               varchar(20)  not null,
    flexible           boolean      not null default false,
    start_time         time         not null,
    end_time           time         not null,
    break_minutes      integer      not null default 0 check (break_minutes between 0 and 240),
    full_day_minutes   integer      not null check (full_day_minutes between 30 and 1440),
    half_day_minutes   integer      not null check (half_day_minutes between 15 and 1440),
    late_grace_minutes integer      not null default 10 check (late_grace_minutes between 0 and 240),
    early_grace_minutes integer     not null default 10 check (early_grace_minutes between 0 and 240),
    active             boolean      not null default true,
    created_at         timestamptz  not null,
    created_by         uuid,
    updated_at         timestamptz  not null,
    updated_by         uuid,
    version            bigint       not null,
    check (half_day_minutes < full_day_minutes),
    check (not flexible or start_time < end_time)
);
create unique index shifts_name on shifts (tenant_id, lower(name));
create unique index shifts_code on shifts (tenant_id, lower(code));

-- A person's shift from a date. One row per start date; the latest row up to a day is the shift on that day.
-- An empty shift means "the branch's default shift" from that date.
create table employee_shifts (
    id          uuid        primary key,
    tenant_id   uuid        not null references tenants (id),
    employee_id uuid        not null references employees (id),
    shift_id    uuid        references shifts (id),
    valid_from  date        not null,
    created_at  timestamptz not null,
    created_by  uuid,
    updated_at  timestamptz not null,
    updated_by  uuid,
    version     bigint      not null,
    unique (tenant_id, employee_id, valid_from)
);
create index employee_shifts_shift on employee_shifts (tenant_id, shift_id);

-- The shift used for anyone in the branch who has none of their own.
create table location_default_shifts (
    id          uuid        primary key,
    tenant_id   uuid        not null references tenants (id),
    location_id uuid        not null,
    shift_id    uuid        not null references shifts (id),
    created_at  timestamptz not null,
    created_by  uuid,
    updated_at  timestamptz not null,
    updated_by  uuid,
    version     bigint      not null,
    unique (tenant_id, location_id),
    foreign key (tenant_id, location_id) references locations (tenant_id, id)
);

-- A named list of holidays for one year. The sample flag marks starting lists Jolimate ships, until HR confirms them.
create table holiday_calendars (
    id             uuid         primary key,
    tenant_id      uuid         not null references tenants (id),
    name           varchar(100) not null,
    year           smallint     not null check (year between 2000 and 2100),
    country        varchar(2),
    optional_limit integer      not null default 2 check (optional_limit between 0 and 30),
    sample         boolean      not null default false,
    active         boolean      not null default true,
    created_at     timestamptz  not null,
    created_by     uuid,
    updated_at     timestamptz  not null,
    updated_by     uuid,
    version        bigint       not null
);
create unique index holiday_calendars_name on holiday_calendars (tenant_id, year, lower(name));

create table holidays (
    id           uuid         primary key,
    tenant_id    uuid         not null references tenants (id),
    calendar_id  uuid         not null references holiday_calendars (id),
    holiday_date date         not null,
    name         varchar(100) not null,
    optional     boolean      not null default false,
    active       boolean      not null default true,
    created_at   timestamptz  not null,
    created_by   uuid,
    updated_at   timestamptz  not null,
    updated_by   uuid,
    version      bigint       not null,
    unique (tenant_id, calendar_id, holiday_date)
);

-- The calendar a branch follows in a year (one per branch per year).
create table location_holiday_calendars (
    id          uuid        primary key,
    tenant_id   uuid        not null references tenants (id),
    location_id uuid        not null,
    calendar_id uuid        not null references holiday_calendars (id),
    year        smallint    not null,
    created_at  timestamptz not null,
    created_by  uuid,
    updated_at  timestamptz not null,
    updated_by  uuid,
    version     bigint      not null,
    unique (tenant_id, location_id, year),
    foreign key (tenant_id, location_id) references locations (tenant_id, id)
);
create index location_holiday_calendars_calendar on location_holiday_calendars (tenant_id, calendar_id);

-- The weekly-off pattern now has dates: every row belongs to the version that starts on effective_from. The pattern
-- in force on a day is the version with the latest start date up to that day. Rows that already exist start in 1970.
alter table location_weekly_offs add column effective_from date not null default date '1970-01-01';
-- A version with no weekly offs at all is stored as one marker row with day 0.
alter table location_weekly_offs drop constraint location_weekly_offs_day_of_week_check;
alter table location_weekly_offs add constraint location_weekly_offs_day_of_week_check check (day_of_week between 0 and 7);
do $$
declare name text;
begin
    select conname into name from pg_constraint
    where conrelid = 'location_weekly_offs'::regclass and contype = 'u';
    execute format('alter table location_weekly_offs drop constraint %I', name);
end $$;
alter table location_weekly_offs
    add constraint location_weekly_offs_version_day unique (tenant_id, location_id, effective_from, day_of_week, half_day);

do $$
declare t text;
begin
    foreach t in array array['shifts', 'employee_shifts', 'location_default_shifts', 'holiday_calendars', 'holidays',
                             'location_holiday_calendars']
    loop
        execute format('alter table %I enable row level security', t);
        execute format('alter table %I force row level security', t);
        execute format('create policy %I on %I using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id())',
                       t || '_company', t);
    end loop;
end $$;
