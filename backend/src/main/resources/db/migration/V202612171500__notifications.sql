-- In-app messages, the company's own wording for messages, and each person's choices.
create table notifications (
    id         uuid         primary key,
    tenant_id  uuid         not null references tenants (id),
    user_id    uuid         not null references users (id),
    type       varchar(60)  not null,
    title      varchar(200) not null,
    body       varchar(4000) not null,
    link       varchar(300),
    created_at timestamptz  not null,
    read_at    timestamptz
);
create index notifications_user on notifications (tenant_id, user_id, created_at desc, id);
create index notifications_unread on notifications (tenant_id, user_id) where read_at is null;

create table notification_templates (
    id         uuid         primary key,
    tenant_id  uuid         not null references tenants (id),
    type       varchar(60)  not null,
    subject    varchar(200) not null,
    body       varchar(4000) not null,
    created_at timestamptz  not null,
    created_by uuid,
    updated_at timestamptz  not null,
    updated_by uuid,
    version    bigint       not null,
    unique (tenant_id, type)
);

create table notification_preferences (
    id        uuid        primary key,
    tenant_id uuid        not null references tenants (id),
    user_id   uuid        not null references users (id),
    type      varchar(60) not null,
    email     boolean     not null,
    in_app    boolean     not null,
    unique (tenant_id, user_id, type)
);

alter table notifications enable row level security;
alter table notifications force row level security;
create policy notifications_company on notifications
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());
alter table notification_templates enable row level security;
alter table notification_templates force row level security;
create policy notification_templates_company on notification_templates
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());
alter table notification_preferences enable row level security;
alter table notification_preferences force row level security;
create policy notification_preferences_company on notification_preferences
    using (tenant_id = current_tenant_id()) with check (tenant_id = current_tenant_id());
