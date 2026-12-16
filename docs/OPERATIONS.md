# Development operations and recovery

## Migrations

Flyway executes versioned SQL using the migration login before JPA schema validation. Hibernate never creates or updates the schema. Do not edit an applied migration: add a new version with a forward correction. Startup must fail on a checksum or schema mismatch. There is intentionally no destructive automatic rollback or `clean` command.

Before applying production migrations, take a verified PostgreSQL backup using a controlled administrative identity so RLS does not silently omit tenant rows. Test restoration to a separate database. For a failed transactional migration, inspect PostgreSQL/Flyway history and error logs, correct the unapplied migration, and retry only after verifying rollback. Never run Flyway repair to hide an unexplained checksum difference. For an already committed bad migration, prefer a forward fix; restore a backup only with an explicit recovery plan and reconciliation of subsequent writes.

## Database roles

The initialization script creates separate non-superuser migration and application accounts. The migration login owns the tables and grants the runtime only explicitly needed operations. Use managed credentials and rotation in deployed environments. PostgreSQL's bootstrap administrator is only for local setup/test fixtures, never application runtime.

Do not delete development volumes as a routine fix. They contain database and Keycloak state. Bootstrap scripts and realm import apply only when initializing new state. Use new migrations and deliberate administrative changes for existing state.

## Health and observability

`/actuator/health` is public and exposes only a summary. Liveness/readiness endpoints are available. A server-generated UUID appears in `X-Correlation-ID`, application errors and log context; client-supplied correlation strings are not trusted. Standard logs go to stdout for collection by the deployment's logging system. SQL binding logging is not enabled. No secrets, token payloads or passwords are logged by application code.

## Creating logins from the employee page

"Give login access" (employee page, Account access) creates the login in Keycloak and the matching company membership. It
uses a Keycloak service account, `hrerp-provisioner`, whose secret is `KEYCLOAK_PROVISIONER_SECRET`. With the secret blank
the feature answers "not set up" and nothing else changes.

- The service account may only manage users: realm-management roles `manage-users`, `view-users`, `query-users`, full scope
  off, client scope `kc-admin-api` only. It must not hold realm-admin, client or role management rights.
- Keycloak 26.8 also requires two things on its token, otherwise the admin API answers 401: the client scope `kc-admin-api`
  and the audience `<public Keycloak URL>/admin/realms/<realm>` (audience mapper `admin-api-audience`). In `hrerp-realm.json`
  this URL is `http://localhost:8180/...`; in production it must be the real public URL of Keycloak.
- The app reaches Keycloak through `KEYCLOAK_ADMIN_URL` (in Docker `http://identity:8080`); realm and client id through
  `KEYCLOAK_REALM` and `KEYCLOAK_PROVISIONER_ID`.
- The realm import only runs on first start. On an existing Keycloak the client must be created or changed by hand with the
  same settings (the local one was done through the admin REST API).
- Rotate the secret like any credential: change it in Keycloak and in the application environment together.
- The temporary password is returned once to the administrator, never stored or logged by the application, and Keycloak forces
  the person to choose a new one at first sign-in. A lost temporary password has to be reset in Keycloak; there is no reset
  screen yet. No email is sent (email is a separate production prerequisite).
- If the database step fails after the login was created, the application deletes the login again. A login left behind
  (for example if that deletion also fails; it is logged) has no company or roles and can reach nothing.

## Platform administration and creating companies

The **Companies (platform)** screen (`/platform`) lets a platform administrator list the companies, create one with its first
administrator, rename it and set it Active, Trial or Suspended. It uses the same Keycloak service account as "Give login access".

- A platform administrator runs the product, not a company. They are not a member of any company and cannot read any company's
  records; the screen shows only the company list, status and a change history (`platform_audit_logs`, append-only).
- Platform rights come **only** from the `platform_admins` table. Nothing in the sign-in token grants them, and the application
  cannot write that table: there is deliberately no screen or endpoint that makes a platform administrator.
- Add the first platform administrator by hand, as the database administrator (not the application login). The person must
  already have a Keycloak login. The `user_accounts` row uses the same issuer and subject the application sees (the Keycloak
  user id):

  ```sql
  INSERT INTO user_accounts(id,issuer,subject,display_name,status)
  VALUES (gen_random_uuid(),'<issuer, e.g. https://login.example.com/realms/hrerp>','<Keycloak user id>','<name>','ACTIVE')
  ON CONFLICT (issuer,subject) DO NOTHING;
  INSERT INTO platform_admins(user_id)
  SELECT id FROM user_accounts WHERE issuer='<issuer>' AND subject='<Keycloak user id>';
  ```

  To remove the right: `UPDATE platform_admins SET status='DISABLED' WHERE user_id=...`.
- **A platform administrator must have no company access.** Before granting the right, make sure the account has no active
  company membership: `SELECT t.code,m.status FROM tenant_memberships m JOIN tenants t ON t.id=m.tenant_id WHERE m.user_id=...`.
  If it has some, first make sure every one of those companies keeps another administrator, then disable the membership
  (`UPDATE tenant_memberships SET status='DISABLED' ...`, never delete: audit history points at it) and set any
  `employee_user_links` row of that membership to `INACTIVE`. The application enforces the other direction (V38): a login that
  holds the platform right cannot be named as a company's first administrator (`LOGIN_IS_PLATFORM_ADMIN`). The platform
  administrator then lands on the Companies page on sign-in and has no company picker.
- Creating a company makes, in one database transaction: the company (always `SHARED`), its profile (country, currency, time
  zone), the built-in `HR_ADMIN` role holding every permission, and the first administrator as an active whole-company member
  with that role.
- **The first administrator** is either a **new login** (created in Keycloak first with a one-time temporary password, shown
  once, never stored or logged, and removed again if the database step fails) or an **existing login** (the person already signs
  in, for example because they administer another company). For an existing login nothing is created in Keycloak, no password
  is shown, and the person's login is never deleted, even if the database step fails. The login is found by its Keycloak
  username or email; it must be enabled in Keycloak and in the application. One identity can therefore hold several companies.
- **`HR_ADMIN` follows the permission catalog.** The built-in role of a company made by the platform is flagged
  `roles.tracks_all_permissions`; a database trigger on `permissions` (V37) gives it every permission added by a later
  migration, so migration authors need to do nothing for these companies. Roles that are not flagged (the development fixture
  companies, hand-made roles) are never widened automatically. V37 flagged the `HR_ADMIN` roles that already held every
  permission.
- **The company code can be changed** (platform screen, Code field). It is only a label: nothing refers to it as a key. It must
  stay unique and well formed, and each change is recorded in the history.
- Dedicated deployments are not part of this product plan (owner decision, 15 December 2026). The platform routes answer 403
  `PLATFORM_UNAVAILABLE` if `DEPLOYMENT_MODE=DEDICATED` is ever set.

## Sign-out

"Sign out" ends both the application session and the Keycloak session (single sign-out). The backend answers the sign-out
request with a JSON address (`redirectUrl`) that the browser then visits: Keycloak's end-session endpoint with the ID token
hint, and a return address. Without this, the next "Sign in" was accepted silently because Keycloak still knew the person.

- `OIDC_END_SESSION_URI` (default: the issuer plus `/protocol/openid-connect/logout`) must be an address the browser can reach.
- `OIDC_POST_LOGOUT_URI` (default `http://localhost:5273/`) is where the browser returns afterwards. It must be listed in the
  Keycloak client `hrerp-web` under `post.logout.redirect.uris`, otherwise Keycloak refuses the sign-out. Set both to the real
  public address in production.
- Signing out in one browser tab ends the Keycloak session for every tab and application that uses that realm.

## Production prerequisites remaining

- The included Nginx image serves the built frontend and proxies `/api`, `/oauth2` and `/login` through one origin. Adapt and validate its external host/TLS configuration for deployment.
- TLS, secure cookies, correct external redirect URIs and a fixed trusted identity issuer.
- Persisted production Keycloak or another configured standards-based provider; SMTP, MFA and recovery policies.
- Do not ship development realm fixtures, development passwords, `start-dev`, or the Vite dev server.
- Configure trusted reverse proxies explicitly before enabling forwarded-header processing.
- Separate dedicated-deployment infrastructure and restrict tenant ID as documented.
- Implement and validate the remaining Phase 0 services and permissions before production use.

## Company administration (V39)

- New permissions: `audit.view`, `document.view`, `document.manage`, `ess.document.view`. HR_ADMIN roles of platform-made companies receive them automatically; add them to other roles under "Roles and permissions". Employees need `ess.document.view` to read shared documents.
- Company documents are stored in PostgreSQL (`private_generated_documents`), so database backups contain them. Limit 2 MB per file; no virus scanning; files are archived, never deleted.
- A reverse proxy in front of the application must accept request bodies of at least 4 MB (see `frontend/nginx.conf`).
