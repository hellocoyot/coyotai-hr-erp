-- Users are global (one login per person), so these tables have no tenant_id.
create table users (
    id              uuid primary key,
    email           varchar(254) not null unique check (email = lower(email)),
    full_name       varchar(200) not null,
    password_hash   varchar(255),
    status          varchar(20)  not null check (status in ('INVITED', 'ACTIVE', 'SUSPENDED')),
    platform_admin  boolean      not null default false,
    failed_attempts integer      not null default 0,
    locked_until    timestamptz,
    created_at      timestamptz  not null,
    updated_at      timestamptz  not null,
    version         bigint       not null
);

create table user_tokens (
    id         uuid primary key,
    user_id    uuid        not null references users (id),
    purpose    varchar(20) not null check (purpose in ('INVITE', 'RESET')),
    token_hash varchar(64) not null unique,
    created_at timestamptz not null,
    expires_at timestamptz not null,
    used_at    timestamptz
);
create index user_tokens_user_idx on user_tokens (user_id);

create table login_events (
    id          uuid primary key,
    user_id     uuid references users (id),
    email       varchar(254) not null,
    outcome     varchar(20)  not null,
    ip_address  varchar(45),
    user_agent  varchar(300),
    occurred_at timestamptz  not null
);
create index login_events_user_idx on login_events (user_id, occurred_at desc);

-- Spring Session (server-side sessions).
create table spring_session (
    primary_id            char(36) not null primary key,
    session_id            char(36) not null,
    creation_time         bigint   not null,
    last_access_time      bigint   not null,
    max_inactive_interval int      not null,
    expiry_time           bigint   not null,
    principal_name        varchar(100)
);
create unique index spring_session_ix1 on spring_session (session_id);
create index spring_session_ix2 on spring_session (expiry_time);
create index spring_session_ix3 on spring_session (principal_name);

create table spring_session_attributes (
    session_primary_id char(36)     not null references spring_session (primary_id) on delete cascade,
    attribute_name     varchar(200) not null,
    attribute_bytes    bytea        not null,
    primary key (session_primary_id, attribute_name)
);
