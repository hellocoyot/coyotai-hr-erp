# Backend guide for beginners

This guide covers the backend (the Java part) in this order:

1. [The big picture](#1-the-big-picture)
2. [Java syntax](#2-java-syntax)
3. [Spring words that start with @](#3-spring-words-that-start-with-)
4. [SQL syntax](#4-sql-syntax)
5. [One request, line by line](#5-one-request-line-by-line)
6. [How data stays safe](#6-how-data-stays-safe)
7. [Every backend file](#7-every-backend-file)
8. [Settings and build files](#8-settings-and-build-files)
9. [If I change something, what happens?](#9-if-i-change-something-what-happens)
10. [Words to know](#10-words-to-know)

Don't try to learn it all at once. Read sections 1, 2 and 5 first.

---

## 1. The big picture

The backend is a program that waits for requests, checks them, reads or writes the database and sends an answer.

```
Browser ──request──► Controller ──► Service ──► Database
Browser ◄──answer─── Controller ◄── Service ◄── Database
```

| Part | Job |
|---|---|
| **Controller** | Receives the request. No business rules. |
| **Service** | Checks rules and permissions, does the work. |
| **Repository** | Only reads and writes data (used in a few places; most services write SQL directly). |
| **DTO** | The shape of the data coming in or going out. |

A request and answer look like this:

```
POST /api/v1/tenant/<company id>/employees
{ "basic": { "firstName": "Test", "lastName": "Employee" }, ... }

201 Created
{ "id": "...", "employeeCode": "EMP00001", ... }
```

This text format is called **JSON**.

| Method | Meaning | | Answer code | Meaning |
|---|---|---|---|---|
| GET | read | | 200 / 201 | OK / created |
| POST | create or do an action | | 400 | bad input |
| PUT / PATCH | change | | 401 / 403 | not signed in / not allowed |
| DELETE | remove | | 404 / 409 | not found / conflict |

---

## 2. Java syntax

### Package and import

```java
package com.company.hrerp.employee;   // which folder this file belongs to
import java.util.UUID;                // use code from somewhere else
import java.util.*;                   // * means everything in that package
```

Every statement ends with `;`. Blocks are wrapped in `{ }`. `//` and `/* */` are comments.

### Class and object

```java
public class HrErpApplication {
    public static void main(String[] args) {
        SpringApplication.run(HrErpApplication.class, args);
    }
}
```

- `class`: a blueprint holding data and actions. An **object** is one thing made from it.
- `public`: other code can use it. `private`: only this class can.
- `static`: belongs to the class itself, so no object is needed.
- `void`: returns nothing.
- `main`: where the program starts.

### Variables and types

```java
String name = "Asha";        // text
int count = 5;               // whole number
boolean draft = false;       // true or false
UUID id = UUID.randomUUID(); // a long unique ID
LocalDate joined;            // a date without time
var total = 10;              // Java works out the type itself
final int max = 100;         // cannot be changed later
```

Types with a capital letter, such as `String`, can be `null` (no value). `int` and `boolean` cannot.

### Method

```java
public boolean has(UUID tenant, String permission) {
    return ...;
}
```

Read it as: *public*, returns *true/false*, is named *has*, and takes two inputs.

### Constructor

```java
public class AccessService {
    private final JdbcTemplate jdbc;                              // a field
    public AccessService(JdbcTemplate jdbc) { this.jdbc = jdbc; } // constructor
}
```

The constructor runs when the object is made. `this.jdbc` is the field; `jdbc` is the input. **Spring calls this for you** and supplies the `JdbcTemplate`. This is called **dependency injection**.

### Record

```java
public record Contact(String name, String relationship, String mobile) {}
```

A short way to make a class that only holds data. You read a value with `contact.name()`.

### Interface

```java
public interface WorkflowDomain {
    boolean supports(String domain);
    void decided(Membership actor, String domain, UUID resource, boolean approved);
}
```

A promise: any class that `implements` it must have these methods. It lets the approval engine work with leave, payroll, offers and more without knowing their details.

### Generics `< >`

```java
List<Address> addresses;        // a list of addresses, in order
Set<String> permissions;        // no duplicates
Map<String, Object> row;        // name → value pairs
Page<Employee> page;            // one page of employees
public <T> T inTenant(...)      // T = "any type, decided by the caller"
```

### Conditions and loops

```java
if (!prior.isEmpty()) return prior.getFirst();     // ! means "not"
for (String code : codes) { ... }                  // do this for each one
String status = draft ? "DRAFT" : "ACTIVE";        // short if-else
```

`&&` means "and", `||` means "or", `==` compares simple values, and `.equals()` compares text and objects.

### Lambda `->`

```java
return tenants.inScopedTenant(tenant, m -> {
    // m is the user's membership in this company
    return employees.summary(m);
});
```

A small function passed to another method. Here it means: "first set up the company safely, **then** run this code". You will see this in almost every service method.

```java
source.stream().map(ApiValues::dates).toList();
```

`stream().map(...)` changes every item in a list. `ApiValues::dates` means "use the `dates` method".

### Text block `"""`

```java
jdbc.update("""
    INSERT INTO employees(id, tenant_id) VALUES(?, ?)
    """, id, tenant);
```

Text over several lines, mostly used for SQL. Each `?` is filled by the next value, in order.

### Errors

```java
throw new ApiException(HttpStatus.FORBIDDEN, "PERMISSION_DENIED", "You do not have permission for this action.");
```

`throw` stops the method immediately. [ApiErrors.java](../../backend/src/main/java/com/company/hrerp/shared/exception/ApiErrors.java) catches it and turns it into an answer for the browser.

### Other forms you will meet

```java
if (value instanceof java.sql.Date date) ...   // is it a date? if so, call it "date"
try (var x = open()) { ... }                    // closes x automatically
"s.%s=?".formatted(column)                      // puts column where %s is
```

Many files here are written very densely, with several statements on one line. Split them at each `;` as you read.

---

## 3. Spring words that start with @

**Spring Boot** is the framework that runs the backend. A word starting with `@` is an **annotation**: a label that tells Spring what to do.

| Annotation | Meaning |
|---|---|
| `@SpringBootApplication` | This is the app; start here |
| `@RestController` | This class answers web requests |
| `@Service` | This class holds business logic |
| `@Component` | Spring should create and manage this |
| `@Repository` | This class reads and writes data |
| `@RequestMapping("/api/...")` | The starting address for the class |
| `@GetMapping` `@PostMapping` `@PutMapping` `@PatchMapping` | Which method and address call this |
| `@PathVariable` | A value taken from the address, such as `{tenantId}` |
| `@RequestBody` | Turn the JSON sent in into a Java object |
| `@ModelAttribute` | Fill an object from the `?search=...` part of the address |
| `@ResponseStatus` | Which answer code to send |
| `@Valid` | Check the input rules |
| `@NotNull` `@NotBlank` `@Size` `@Email` `@Past` `@Pattern` | The input rules themselves |
| `@Value("${...}")` | Read a setting |
| `@RestControllerAdvice` `@ExceptionHandler` | Turn errors into answers |

Example from [EmployeeController.java](../../backend/src/main/java/com/company/hrerp/employee/EmployeeController.java):

```java
@PostMapping @ResponseStatus(HttpStatus.CREATED)
public Employee create(@PathVariable UUID tenantId, @Valid @RequestBody Registration body) {
    return service.create(tenantId, body);
}
```

"When a POST arrives, read the company ID from the address and the employee from the JSON, check it, call the service and answer 201 with the new employee."

---

## 4. SQL syntax

SQL is the language of the database. Data lives in **tables** made of rows and columns.

```sql
SELECT id FROM employees WHERE tenant_id = ?;            -- read
INSERT INTO audit_logs(id, action) VALUES(?, ?);         -- add
UPDATE employees SET first_name = ? WHERE id = ?;        -- change
DELETE FROM some_table WHERE id = ?;                     -- remove
```

Creating a table (from `V3__employee_core.sql`):

```sql
CREATE TABLE employees(
  id uuid PRIMARY KEY,                              -- unique for each row
  tenant_id uuid NOT NULL REFERENCES tenants(id),   -- must point to a real company
  first_name varchar(100) NOT NULL,                 -- text up to 100, required
  record_status varchar(10) NOT NULL
      CHECK(record_status IN ('DRAFT','ACTIVE','INACTIVE')),  -- only these values
  version bigint NOT NULL DEFAULT 0,
  UNIQUE(tenant_id, employee_code)                  -- no repeats inside one company
);
```

Protection rules in the same file:

```sql
ALTER TABLE employees ENABLE ROW LEVEL SECURITY;
ALTER TABLE employees FORCE ROW LEVEL SECURITY;
CREATE POLICY employees_read ON employees
  FOR SELECT USING (has_permission(tenant_id, 'employee.profile.view'));
GRANT SELECT, INSERT ON employees TO hrerp_app;
```

The **database itself** refuses to show a row the user has no right to see. `GRANT` says what the app is allowed to do with the table.

---

## 5. One request, line by line

Creating an employee: [EmployeeService.java:38](../../backend/src/main/java/com/company/hrerp/employee/EmployeeService.java#L38).

```java
public Employee create(UUID tenant, Registration body) {
  return tenants.inScopedTenant(tenant, m -> {
```
Open a transaction, check you belong to the company, then run the code inside.

```java
    access.require(tenant, "employee.profile.create");
    access.require(tenant, "employee.profile.view");
```
Stop with "403" if you lack either permission.

```java
    employees.lockTenant(tenant);
```
Make other requests for this company wait, so two people can't get the same employee code.

```java
    var prior = jdbc.queryForList("SELECT id FROM employees WHERE tenant_id=? AND registration_key=?", ...);
    if (!prior.isEmpty()) return response(m, prior.getFirst());
```
Was this exact form already sent (a double click)? Return the existing employee.

```java
    if (!body.draft()) {
        access.require(tenant, "employee.employment.update");
        if (body.employment() == null) throw invalid("Employment details are required...");
        validateEmployment(m, null, body.employment());
    }
```
A real employee (not a draft) needs valid job details.

```java
    UUID id = UUID.randomUUID();
    String code = nextCode(tenant, body.manualCode());
    jdbc.update("INSERT INTO employees(...) VALUES(?,...)", ...);
```
Make an ID and a code such as `EMP00001`, then save the row.

```java
    savePersonal(...);                 // private details, if given and permitted
    writeEmployment(...);              // department, job title, joining date
    history(m, id, "JOINED", ...);     // timeline entry
    audit.record(m, "employee.created", id);   // who did it
    return response(m, id);
```

A **transaction** means all or nothing: if any line fails, none of the changes are saved.

---

## 6. How data stays safe

```
1. Login            SecurityConfiguration   who are you?
2. Company          TenantTransactions      do you belong to it?
3. Permission       AccessService           may you do this?
4. Branch or entity AccessService           is this record in your area?
5. Database rules   row level security      checked again in the database
6. Record           AuditService            what was done, and by whom
```

Also:
- **CSRF token**: a secret value that stops another website from sending requests as you.
- **Version number**: if two people edit the same record, the second gets "409 conflict" instead of overwriting.
- **Correlation ID**: each request gets an ID, shown with errors, so you can find it in the logs.

---

## 7. Every backend file

All paths are under `backend/src/main/java/com/company/hrerp/`.

A `...Controller` receives requests, a `...Service` does the work and a `...Dtos` file defines data shapes.

### Start and shared setup
| File | What it does |
|---|---|
| `HrErpApplication` | Starts the backend |
| `infrastructure/ApplicationClock` | Supplies the current time (tests can replace it) |
| `infrastructure/security/SecurityConfiguration` | Login rules and which addresses need it |
| `infrastructure/security/CurrentIdentity` | Who is signed in |
| `infrastructure/security/SecurityProblem` | The answer sent when security blocks a request |
| `infrastructure/security/OpenApiConfiguration` | Settings for the API documentation page |
| `infrastructure/tenancy/TenantTransactions` | Keeps companies separate |
| `infrastructure/persistence/RuntimeRoleGuard` | Stops startup if the database user is too powerful |
| `infrastructure/observability/CorrelationFilter` | Gives each request an ID |

### Login, companies, organisation
| File | What it does |
|---|---|
| `identity/authentication/SessionController` | Tells the browser whether you are signed in |
| `identity/authorization/AccessController` | Lists your permissions |
| `identity/authorization/AccessService` | Checks permissions and scope |
| `identity/user/MembershipDirectory` and `...Controller` | Lists users of a company |
| `platform/tenant/MembershipController` | "Which companies can I open?" |
| `platform/tenant/TenantMembershipRepository` | Reads that list from the database |
| `organization/profile/OrganizationProfile` | The company profile data |
| `organization/profile/...Controller`, `...Service`, `...Repository` | Show the company profile |
| `organization/master/MasterController`, `MasterService` | Departments, branches, job titles and similar lists |

### Employees (`employee/`)
| File | What it does |
|---|---|
| `EmployeeController`, `EmployeeService` | Create, view and change employees |
| `EmployeeRepository` | Employee search, pages and counts |
| `EmployeeDtos` | Employee data shapes and input rules |
| `EmployeeAccountController`, `...Service` | Link an employee to a login |
| `EmployeeSelfServiceController`, `EmployeeSelfService` | Your own profile |
| `EmployeeDashboardController` | Your own dashboard |

### Onboarding (`onboarding/`)
| File | What it does |
|---|---|
| `OnboardingController`, `OnboardingService`, `OnboardingDtos` | Task checklists for new joiners |

### Time and leave
| File | What it does |
|---|---|
| `time/TimeController`, `TimeService`, `TimeDtos` | Calendars, shifts, schedules, punches |
| `time/AttendanceCalculator` | Works out hours from punches |
| `time/RegularizationController`, `...Service` | Fixing missed punches |
| `time/OvertimeController`, `OvertimeService` | Overtime and time off in return |
| `time/TimeReportController`, `...Service` | Reports and CSV export |
| `leave/LeaveController`, `LeaveService`, `LeaveDtos` | Leave types, balances and requests |

### Payroll (`payroll/`)
| File | What it does |
|---|---|
| `PayrollConfigurationController`, `...Service` | Salary parts, structures, periods, assignments |
| `PayrollInputController`, `...Service` | One-off monthly amounts |
| `PayrollRunController`, `...Service`, `PayrollRunDtos` | Calculate, approve and finalise a month |
| `SalaryCalculator` | The salary maths |
| `DecimalFormula` | Safely reads formulas with decimal numbers |
| `PayrollAttendance` | Finds unpaid days |
| `PayslipController`, `PayslipService` | Payslip files |
| `PayrollSelfService` | Your own salary |
| `PayrollDtos` | Data shapes |

### Recruitment (`recruitment/`)
| File | What it does |
|---|---|
| `RecruitmentController`, `...Service`, `...Dtos` | Staff requests and job openings |
| `CandidateController`, `...Service`, `...Dtos` | Candidates, applications, resumes |
| `PipelineRules` | Which application stage can follow which |
| `InterviewController`, `...Service`, `...Dtos` | Interviews and feedback |
| `EvaluationRules` | Interview scoring rules |
| `AssessmentController`, `...Service`, `...Dtos`, `AssessmentRules` | Tests and their scores |
| `SelectionController`, `...Service`, `...Dtos` | Choosing a candidate, with approval |
| `OfferController`, `...Service`, `...Dtos` | Job offers |

### Shared tools (`shared/`)
| File | What it does |
|---|---|
| `workflow/WorkflowController`, `WorkflowService` | The one approval engine |
| `workflow/WorkflowDomain` | What a feature must provide to use approvals |
| `notification/NotificationController`, `...Service` | In-app notifications |
| `notification/EmailController`, `EmailService`, `EmailTransport` | Email templates, queue and sending |
| `document/GeneratedDocumentStore` | Saves and downloads private PDFs |
| `document/FinancialPdf`, `LetterPdf`, `PdfText` | Draw payslips and letters |
| `document/PdfUploadValidation` | Checks uploaded PDFs |
| `document/LetterTemplate...` (Controller, Service, Rules), `LetterDtos` | HR letter templates |
| `audit/AuditService` | Records who did what |
| `exception/ApiException`, `ApiErrors` | Errors and how they are answered |
| `api/ApiValues` | Formats dates consistently |
| `api/StrictInput` | Rejects unknown settings |
| `export/Csv` | Safe CSV cells |

---

## 8. Settings and build files

| File | What it does |
|---|---|
| [backend/pom.xml](../../backend/pom.xml) | Maven: the Java version and the libraries used |
| [application.yml](../../backend/src/main/resources/application.yml) | Settings: database, login, port. `${NAME:default}` means "use NAME, or else default" |
| [backend/Dockerfile](../../backend/Dockerfile) | How to package the backend |
| [compose.yml](../../compose.yml) | Starts all the services together |
| `.env` | Passwords for your Mac. Never commit it |
| `backend/src/main/resources/db/migration/` | Database changes, V1 to V32 |
| `backend/src/test/java/` | Automatic tests. `TenantIsolationTest` is the large one using a real database |

---

## 9. If I change something, what happens?

| You want to change | Files to edit | Watch out for |
|---|---|---|
| An input rule (say, name length) | The `...Dtos` file | The database column may have its own limit |
| A business rule | The `...Service` file | Run the tests |
| A new request address | `...Controller` and `...Service`, then the frontend | Check permission in the service |
| A salary calculation | `SalaryCalculator`, `DecimalFormula` | Run `SalaryCalculatorTest` |
| A database table | A **new** file `V33__name.sql` | Never edit V1 to V32 |
| Permissions | A new migration, plus role grants | Nobody gets a new permission automatically |
| A setting | `application.yml`, `.env.example`, `compose.yml` | Restart the backend |

### Example: add a "nickname" to employees

1. New migration `V33__employee_nickname.sql`:
   ```sql
   ALTER TABLE employees ADD COLUMN nickname varchar(100);
   ```
2. `EmployeeDtos`: add `@Size(max=100) String nickname` to the input and output records.
3. `EmployeeService`: add it to the `INSERT` and `UPDATE`.
4. `EmployeeRepository`: include it when reading.
5. Frontend: `people/types.ts`, `people/EmployeeForms.tsx`, `people/EmployeeProfile.tsx`.
6. Fix whatever the compiler and tests report, since other code also creates these records.

### After a change

```bash
mvn -f backend/pom.xml verify          # run tests (Docker must be running)
docker compose up -d --build backend   # rebuild and restart
docker compose logs -f backend         # watch for errors (Ctrl+C to leave)
```

The rebuild is needed: the running backend does not see your edits by itself.

---

## 10. Words to know

| Word | Meaning |
|---|---|
| API | The addresses the backend answers |
| Endpoint | One of those addresses |
| Tenant | One company using the system |
| JSON | The text format for data sent back and forth |
| JDBC | Java's way of running SQL |
| Migration | A numbered database change |
| Transaction | A group of changes that succeed or fail together |
| RLS | Database rules that hide rows you may not see |
| Keycloak | The login server |
| Dependency | A library the project uses |
| Compile | Turn Java code into a runnable program |
