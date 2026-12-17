-- A platform user is either a platform admin (everything) or support (look only).
alter table users add column platform_support boolean not null default false;
alter table users add constraint users_one_platform_role check (not (platform_admin and platform_support));
