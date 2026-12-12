CREATE TABLE tenants (
    id uuid PRIMARY KEY,
    code varchar(40) NOT NULL UNIQUE CHECK (code ~ '^[A-Z][A-Z0-9_]{1,39}$'),
    name varchar(200) NOT NULL,
    status varchar(20) NOT NULL CHECK (status IN ('PROVISIONING','ACTIVE','TRIAL','SUSPENDED')),
    deployment_type varchar(20) NOT NULL CHECK (deployment_type IN ('SHARED','DEDICATED')),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

-- Global identities are keyed by verified OIDC issuer + subject, never by mutable email.
CREATE TABLE user_accounts (
    id uuid PRIMARY KEY,
    issuer varchar(500) NOT NULL,
    subject varchar(255) NOT NULL,
    display_name varchar(200) NOT NULL,
    status varchar(20) NOT NULL CHECK (status IN ('ACTIVE','DISABLED')),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (issuer, subject)
);
CREATE TABLE tenant_memberships (
    id uuid PRIMARY KEY,
    tenant_id uuid NOT NULL REFERENCES tenants(id),
    user_id uuid NOT NULL REFERENCES user_accounts(id),
    status varchar(20) NOT NULL CHECK (status IN ('ACTIVE','DISABLED')),
    access_scope varchar(30) NOT NULL CHECK (access_scope IN ('TENANT','ASSIGNED_BRANCHES','LEGAL_ENTITY')),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (tenant_id, user_id),
    UNIQUE (tenant_id, id)
);
CREATE INDEX memberships_user_idx ON tenant_memberships(user_id, status);

-- First real tenant-owned resource; subsequent domain migrations use the same RLS pattern.
CREATE TABLE organization_profiles (
    tenant_id uuid NOT NULL REFERENCES tenants(id),
    id uuid NOT NULL,
    name varchar(200) NOT NULL,
    country char(2) NOT NULL DEFAULT 'IN',
    currency char(3) NOT NULL DEFAULT 'INR',
    time_zone varchar(100) NOT NULL DEFAULT 'Asia/Kolkata',
    version bigint NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (id),
    UNIQUE (tenant_id),
    UNIQUE (tenant_id, id)
);
CREATE TABLE audit_logs (
    id uuid PRIMARY KEY,
    tenant_id uuid NOT NULL REFERENCES tenants(id),
    actor_id uuid NOT NULL,
    action varchar(100) NOT NULL,
    target_id uuid NOT NULL,
    correlation_id uuid NOT NULL,
    occurred_at timestamptz NOT NULL DEFAULT now(),
    FOREIGN KEY (tenant_id, actor_id) REFERENCES tenant_memberships(tenant_id, user_id)
);
CREATE INDEX audit_tenant_time_idx ON audit_logs(tenant_id, occurred_at DESC);

ALTER TABLE user_accounts ENABLE ROW LEVEL SECURITY;
ALTER TABLE user_accounts FORCE ROW LEVEL SECURITY;
CREATE POLICY own_identity ON user_accounts FOR SELECT USING (
    issuer = current_setting('app.issuer', true) AND subject = current_setting('app.subject', true)
);
ALTER TABLE tenant_memberships ENABLE ROW LEVEL SECURITY;
ALTER TABLE tenant_memberships FORCE ROW LEVEL SECURITY;
CREATE POLICY own_memberships ON tenant_memberships FOR SELECT USING (
    user_id IN (SELECT id FROM user_accounts WHERE status = 'ACTIVE')
);
ALTER TABLE tenants ENABLE ROW LEVEL SECURITY;
ALTER TABLE tenants FORCE ROW LEVEL SECURITY;
CREATE POLICY authorized_tenants ON tenants FOR SELECT USING (
    id IN (SELECT tenant_id FROM tenant_memberships WHERE status = 'ACTIVE')
);

CREATE FUNCTION authorized_tenant(row_tenant uuid) RETURNS boolean
LANGUAGE sql STABLE SECURITY INVOKER SET search_path = pg_catalog, public AS $$
    SELECT row_tenant = nullif(current_setting('app.tenant_id', true), '')::uuid
       AND EXISTS (
           SELECT 1 FROM public.tenant_memberships m JOIN public.tenants t ON t.id = m.tenant_id
           WHERE m.tenant_id = row_tenant AND m.status = 'ACTIVE'
             AND t.status IN ('ACTIVE','TRIAL') AND m.access_scope = 'TENANT'
       )
$$;
REVOKE ALL ON FUNCTION authorized_tenant(uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION authorized_tenant(uuid) TO hrerp_app;

ALTER TABLE organization_profiles ENABLE ROW LEVEL SECURITY;
ALTER TABLE organization_profiles FORCE ROW LEVEL SECURITY;
CREATE POLICY profile_isolation ON organization_profiles
    USING (authorized_tenant(tenant_id)) WITH CHECK (authorized_tenant(tenant_id));
ALTER TABLE audit_logs ENABLE ROW LEVEL SECURITY;
ALTER TABLE audit_logs FORCE ROW LEVEL SECURITY;
CREATE POLICY audit_isolation ON audit_logs
    USING (authorized_tenant(tenant_id)) WITH CHECK (authorized_tenant(tenant_id));

REVOKE ALL ON ALL TABLES IN SCHEMA public FROM PUBLIC;
GRANT USAGE ON SCHEMA public TO hrerp_app;
GRANT SELECT ON tenants, user_accounts, tenant_memberships TO hrerp_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON organization_profiles TO hrerp_app;
GRANT SELECT, INSERT ON audit_logs TO hrerp_app;
