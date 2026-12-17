-- Scheduled jobs: the lock that lets only one server run a job at a time, and the record of every run.
create table shedlock (
    name       varchar(64)  primary key,
    lock_until timestamptz  not null,
    locked_at  timestamptz  not null,
    locked_by  varchar(255) not null
);

create table job_runs (
    id          uuid         primary key,
    job_name    varchar(64)  not null,
    started_at  timestamptz  not null,
    finished_at timestamptz,
    status      varchar(10)  not null check (status in ('RUNNING', 'OK', 'FAILED', 'SKIPPED')),
    message     varchar(500),
    trigger     varchar(10)  not null check (trigger in ('SCHEDULE', 'MANUAL')),
    server      varchar(255)
);
create index job_runs_job on job_runs (job_name, started_at desc);
