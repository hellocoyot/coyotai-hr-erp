# Phase 0 test plan

## 1. Automatic tests

Run all of them (Docker must be running):

```bash
mvn -f backend/pom.xml verify
```

Run one:

```bash
mvn -f backend/pom.xml test -Dtest='TenantIsolationTest#changingTenantIdCannotReadOtherCompany'
```

These Phase 0 tests are in `backend/src/test/java/com/company/hrerp/TenantIsolationTest.java`. All passed on 15 December 2026 (full run: 184 tests, 183 pass; the one failure is a recruitment email test, not Phase 0). They use a temporary database, so your data is not touched.

| What it proves | Test (line) |
|---|---|
| Health page is public and leaks nothing | `healthIsPublicAndDoesNotExposeDatabaseDetails` (187) |
| Not signed in means refused | `unauthenticatedRequestsReturn401RatherThanLoginHtml` (192) |
| Login tokens are not exposed | `publicSessionBootstrapsCsrfWithoutExposingTokens` (195) |
| Bad or expired login tokens are refused | `jwtIssuerAudienceExpiryAndSignatureAreVerified` (248) |
| Other websites cannot send changes as you | `cookieWritesRequireCsrfEvenWithUnrelatedAuthorizationHeader` (254) |
| You see only your own companies | `membershipsAreLimitedToVerifiedIdentity` (200), `unregisteredIdentityHasNoMemberships` (205) |
| You cannot read another company | `changingTenantIdCannotReadOtherCompany` (213) |
| Switching companies does not mix data | `multiMembershipUserCanSwitchAuthorizedTenantsWithoutPoolLeak` (219) |
| Suspended companies and disabled users are blocked | `suspendedTenantIsDeniedEvenWithActiveMembership` (226), `disabledIdentityAndMembershipAreDenied` (231) |
| The database itself separates companies | `rawQueriesFailClosedWithoutTenantOrIdentityContext` (259), `rlsBlocksCrossTenantReadsUpdatesDeletesAndInserts` (268), `contextClearsOnCommitAndRollbackWithSamePooledConnection` (280), `runtimeCannotDisablePoliciesOrModifyGlobalMemberships` (293) |
| Dedicated-client mode allows one company only | `dedicatedDeploymentRestrictsEvenMultiTenantMemberships` (304), `invalidDeploymentConfigurationFailsImmediately` (319) |
| Branch and legal-entity limits work | `branchScopeAppliesToDirectoryDetailsCreationAndExport` (391), `legalEntityScopeDoesNotIncludeAnotherEntityInSameTenant` (523) |
| Organization lists reject bad data | `organizationMasterCyclesDuplicatesAndActiveDependenciesAreBlocked` (509) |
| Actions are audited | `employeeCreationIsAuditedAndKeepsPersonalDataOutOfDirectory` (360) |
| Notifications reach only their owner | `notificationsAreRecipientBoundReadAndDeduplicated` (652) |
| You cannot approve your own request | `leaveRequesterCannotApproveThemselvesAndFailureReservesNothing` (873) |

---

## 2. Tests to do in the running platform

**Before you start**

- Run `docker compose up -d` and open http://localhost:5273.
- Test accounts: `dev.admin` (both companies) and `academy.admin` (Future Academy only). Their local password is given in [README.md](../../README.md).
- Use test data only. Codes use capital letters, numbers, `-` or `_`, at least 2 characters.

Write **Pass** or **Fail** in the last column.

### Login

| No. | Do this | You should see | Result |
|---|---|---|---|
| L1 | Sign in as `dev.admin` | The app opens with your name and companies | |
| L2 | Enter a wrong password | Keycloak refuses it | |
| L3 | Sign out, then open http://localhost:5273/organization | No company data is shown | |
| L4 | Sign in as `academy.admin` | Only Future Academy is listed | |

### Company separation

| No. | Do this | You should see | Result |
|---|---|---|---|
| C1 | As `dev.admin`, switch between the two companies on the company profile page | The name changes to match each time | |
| C2 | Add department `TEST-A` in Future Academy, then switch to Northstar | `TEST-A` is **not** in Northstar | |
| C3 | As `academy.admin`, open http://localhost:5273/api/v1/tenant/10000000-0000-0000-0000-000000000001/organization/profile | `TENANT_ACCESS_DENIED` and no Northstar data | |

### Organization lists (http://localhost:5273/organization/masters)

| No. | Do this | You should see | Result |
|---|---|---|---|
| O1 | Add a legal entity, then a branch under it | Both are saved | |
| O2 | Add a designation, job grade, work location, employment type and employee category | All are saved | |
| O3 | Edit a department name and reload the page | The new name stays | |
| O4 | Add a second department with the same code | It is refused | |
| O5 | Make department B a child of A, then make A a child of B | Refused: a cycle is not allowed | |
| O6 | Open the same department in two tabs. Save in one, then in the other | The second save is refused | |
| O7 | Add an employee in a department, then set that department to inactive | It is refused | |

### Audit

| No. | Do this | You should see | Result |
|---|---|---|---|
| A1 | After O1 to O3, run the query below in pgAdmin (database `hrerp`, port 5433, as the database administrator) | One row for each change, with time and user | |

```sql
SELECT occurred_at, action, actor_id, target_id
FROM audit_logs ORDER BY occurred_at DESC LIMIT 20;
```

### Approvals and notifications

These need an employee linked to a login, so do them after step 1 in `PLAN.md`.

| No. | Do this | You should see | Result |
|---|---|---|---|
| W1 | Set up an approval route, then apply for leave | The request appears in the approver's inbox | |
| W2 | Try to approve your own request | It is refused | |
| W3 | Approve it with the second account | The status changes to approved | |
| W4 | Open notifications for the person who applied | A notification is there and can be marked read | |

### If a test fails

Note the test number, what you did, what you saw and the error's correlation ID. Then run `docker compose logs backend` and search for that ID.
