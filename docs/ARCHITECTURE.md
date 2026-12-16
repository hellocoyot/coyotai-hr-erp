# Foundation architecture

The backend is a modular monolith with feature packages under `com.company.hrerp`: platform tenancy, identity authentication/authorization, organization profile/masters, employee, shared audit/errors, and infrastructure for security, tenancy, persistence and observability. Controllers delegate to services; entities are never returned over REST. The [employee architecture](EMPLOYEE_ARCHITECTURE.md) documents the later permission/master/employee increments and their exact scope guarantees.

## Request and security model

Browser authentication uses confidential OIDC authorization-code login handled by Spring Security. Tokens remain on the server. The browser receives an HttpOnly, SameSite=Lax session cookie with Secure enabled by default. The public session endpoint returns authentication state and a synchronizer CSRF token. Cookie-authenticated writes and logout require that token. Explicit bearer requests are validated by the resource server and use the `hrerp-api` audience. Unrelated Authorization headers do not disable CSRF.

Clients call `/api/v1/me/tenants` to discover authorized organizations and choose one. `/api/v1/tenant/{tenantId}/organization/profile` treats the path tenant ID as a requested selection, never as proof of authorization. The server maps the verified `(issuer, subject)` to an active global account and its active memberships. Unknown identities get no memberships; suspended tenants are denied. Platform endpoints (`/api/v1/platform/**`) need sign-in plus a row in `platform_admins` (V36), checked by the database in every platform function; a platform administrator is not a tenant member and cannot read tenant data. OIDC roles or arbitrary JWT role claims do not grant platform access.

Within a new transaction, `TenantTransactions` sets the verified issuer/subject, validates membership, then sets `app.tenant_id` using `set_config(..., true)`. Settings expire at commit or rollback. The transaction and connection are shared by JDBC and JPA; Open Session in View is disabled. A new transaction is used so nested calls cannot inherit another tenant's Hibernate first-level cache. This executor is synchronous and requires an authenticated identity; background workers must have a separate, explicitly authorized context runner when implemented.

## Database defense

Runtime uses `hrerp_app`, migration uses `hrerp_migrator`. Runtime cannot change memberships/roles/identities, alter schemas, or disable RLS. A startup guard rejects privileged and table-owning runtime accounts. Account and membership policies expose only the verified identity's own records. Legacy profile and audit reads require TENANT scope. Employee operations additionally resolve ASSIGNED_BRANCHES and LEGAL_ENTITY scope; their audit inserts require an active same-tenant actor. See the employee design for database versus service scope enforcement.

RLS protects against missing tenant predicates and guessed object IDs. It does not protect against arbitrary SQL execution with a compromised trusted application role: identity settings are controlled by application code. Use parameterized queries, no user-supplied SQL, and restricted DB network access. Runtime credentials must never reach the browser.

All new tenant-owned tables must include tenant_id, tenant-aware uniqueness and `(tenant_id, referenced_id)` foreign keys, RLS with USING/WITH CHECK, least-privilege grants and real PostgreSQL integration tests. Global identity and tenant registry tables have different policies because membership lookup precedes tenant selection. Audit records are append-only to runtime and now capture transactional master, employee, private-access, employment and export actions.

## Relationships

```mermaid
erDiagram
    USER_ACCOUNTS ||--o{ TENANT_MEMBERSHIPS : joins
    TENANTS ||--o{ TENANT_MEMBERSHIPS : authorizes
    TENANTS ||--o| ORGANIZATION_PROFILES : owns
    TENANTS ||--o{ AUDIT_LOGS : owns
    TENANT_MEMBERSHIPS ||--o{ AUDIT_LOGS : actor
    USER_ACCOUNTS {
        uuid id PK
        string issuer UK
        string subject UK
        string status
    }
    TENANTS {
        uuid id PK
        string code UK
        string status
        string deployment_type
    }
    TENANT_MEMBERSHIPS {
        uuid id PK
        uuid tenant_id FK
        uuid user_id FK
        string status
        string access_scope
    }
    ORGANIZATION_PROFILES {
        uuid id PK
        uuid tenant_id FK
        string name
        bigint version
    }
    AUDIT_LOGS {
        uuid id PK
        uuid tenant_id FK
        uuid actor_id FK
        uuid correlation_id
    }
```

User uniqueness is the pair `(issuer, subject)`. Membership uniqueness is `(tenant_id, user_id)`. Organization profile tenant_id is unique, allowing one profile per tenant. Audit actor integrity uses a composite membership foreign key. No user-to-employee assumptions are introduced.

## Dedicated deployment

`DEPLOYMENT_MODE=DEDICATED` requires a valid `DEDICATED_TENANT_ID`. Membership discovery and tenant execution both restrict access to that tenant, in addition to ordinary membership and RLS checks. It does not provision infrastructure. Registering deployments and managed provisioning arrive in Stage 4. Shared deployments leave the dedicated ID unset. Fully deployed dedicated infrastructure still requires Stage 9 validation.

## Version references

- [Spring Boot requirements](https://docs.spring.io/spring-boot/system-requirements.html)
- [Springdoc Spring Boot 4 integration](https://springdoc.org/)
- [PostgreSQL RLS semantics](https://www.postgresql.org/docs/17/ddl-rowsecurity.html)
- [Vite requirements](https://vite.dev/guide/)
- [Keycloak releases](https://www.keycloak.org/downloads)

## Company administration (V39)

The company profile is written only with `organization.manage` (row-level security). `audit_logs` is read only with `audit.view`; names come from the narrow `audit_actor_names` function. Settings are defined in `SettingsService` and only chosen values are stored per company. Company documents reuse `private_generated_documents` with purpose `COMPANY_DOCUMENT`; a file is readable exactly when its `company_documents` row is. Custom field values are tied to the company's own employees and fields by composite foreign keys, and employee scope is checked in the service.
