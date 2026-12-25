package ai.coyot.hr.employee.api;

import ai.coyot.hr.employee.application.BankAccountService;
import ai.coyot.hr.employee.application.EmployeeException;
import ai.coyot.hr.employee.application.EmployeeService;
import ai.coyot.hr.employee.application.HistoryService;
import ai.coyot.hr.employee.application.IdentifierService;
import ai.coyot.hr.employee.application.JobService;
import ai.coyot.hr.employee.application.PayService;
import ai.coyot.hr.employee.application.PersonRecordService;
import ai.coyot.hr.employee.application.SignInState;
import ai.coyot.hr.employee.domain.PersonRecord;
import ai.coyot.hr.employee.domain.EmployeeJob;
import ai.coyot.hr.employee.domain.Employee.Gender;
import ai.coyot.hr.employee.domain.Employee.MaritalStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Employees' personal details. Permissions and "whose record" are checked in the services. */
@RestController
@RequestMapping("/api/v1/employees")
class EmployeeController {

    record EmployeeRequest(
            @NotBlank @Size(max = 100) String firstName,
            @Size(max = 100) String middleName,
            @NotBlank @Size(max = 100) String lastName,
            @NotNull LocalDate dateOfBirth,
            @NotNull Gender gender,
            @NotBlank @Size(max = 30) String contactNumber,
            @Size(max = 254) String personalEmail,
            @Size(max = 254) String workEmail,
            @Size(max = 5) String bloodGroup,
            @Size(max = 60) String nationality,
            MaritalStatus maritalStatus,
            @Size(max = 500) String residentialAddress,
            @Size(max = 500) String permanentAddress,
            @Size(max = 200) String emergencyContactName,
            @Size(max = 60) String emergencyContactRelationship,
            @Size(max = 30) String emergencyContactPhone,
            Map<String, @Size(max = 500) String> customValues,
            /** Only when adding: send the sign-in invitation to the work email (else the personal email). */
            Boolean sendInvitation,
            /** Only when changing: the version the user was looking at. */
            Long version) {

        EmployeeService.Details details() {
            return new EmployeeService.Details(firstName, middleName, lastName, dateOfBirth, gender, contactNumber,
                    personalEmail, workEmail, bloodGroup, nationality, maritalStatus, residentialAddress,
                    permanentAddress, emergencyContactName, emergencyContactRelationship, emergencyContactPhone,
                    customValues);
        }
    }

    record JobRequest(
            /** The day these details start to apply. */
            @NotNull LocalDate effectiveFrom,
            @NotNull LocalDate dateOfJoining,
            @NotNull UUID designationId,
            @NotNull UUID departmentId,
            /** The branch; the legal entity comes from it. */
            @NotNull UUID locationId,
            @NotNull UUID employmentTypeId,
            @NotNull EmployeeJob.Status employmentStatus,
            UUID categoryId,
            UUID gradeId,
            UUID reportingManagerId,
            @Min(0) @Max(60) Integer probationMonths,
            /** Left empty, it is worked out from the joining date and the probation months. */
            LocalDate confirmationDate,
            LocalDate contractEndDate,
            @Min(0) @Max(365) Integer noticePeriodDays,
            /** Why: shown in the history. */
            @Size(max = 200) String reason) {

        JobService.Input input() {
            return new JobService.Input(effectiveFrom, dateOfJoining, designationId, departmentId, locationId,
                    employmentTypeId, employmentStatus, categoryId, gradeId, reportingManagerId, probationMonths,
                    confirmationDate, contractEndDate, noticePeriodDays, reason);
        }
    }

    record PayRequest(@NotNull BigDecimal annualCtc, @NotNull LocalDate effectiveFrom, @Size(max = 200) String reason) {
    }

    record RecordRequest(
            @NotNull LocalDate date,
            @NotBlank @Size(max = 200) String title,
            @Size(max = 4000) String details,
            @Size(max = 100) String reviewPeriod,
            PersonRecord.Rating rating,
            /** Only when changing: the version the user was looking at. */
            Long version) {

        PersonRecordService.Details input() {
            return new PersonRecordService.Details(date, title, details, reviewPeriod, rating);
        }
    }

    record IdentifierRequest(@NotBlank @Size(max = 40) String value) {
    }

    record BankAccountRequest(
            @NotBlank @Size(max = 200) String holderName,
            @NotBlank @Size(max = 200) String bankName,
            /** Required when adding; empty when changing keeps the stored number. */
            @Size(max = 40) String accountNumber,
            @Size(max = 11) String ifsc,
            Long version) {

        BankAccountService.Details details() {
            return new BankAccountService.Details(holderName, bankName, accountNumber, ifsc);
        }
    }

    record SwitchRequest(boolean active) {
    }

    record Saved(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id) {
    }

    private static final Set<String> CONFLICTS = Set.of("record.changed", "employee.work-email-taken",
            "employee.user-linked", "employee.limit-reached", "record.withdrawn", "customfield.name-taken");

    private final EmployeeService employees;
    private final IdentifierService identifiers;
    private final BankAccountService banks;
    private final JobService jobs;
    private final PayService pay;
    private final HistoryService history;
    private final PersonRecordService personRecords;

    EmployeeController(EmployeeService employees, IdentifierService identifiers, BankAccountService banks,
            JobService jobs, PayService pay, HistoryService history, PersonRecordService personRecords) {
        this.history = history;
        this.personRecords = personRecords;
        this.employees = employees;
        this.identifiers = identifiers;
        this.banks = banks;
        this.jobs = jobs;
        this.pay = pay;
    }

    @GetMapping
    EmployeeService.Page list(@RequestParam(required = false) String q, @RequestParam(required = false) UUID department,
            @RequestParam(required = false) UUID branch, @RequestParam(required = false) EmployeeJob.Status status,
            @RequestParam(required = false) SignInState signIn,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return employees.list(q, department, branch, status, signIn, page, size);
    }

    /** The signed-in person's direct reports. */
    @GetMapping("/team")
    List<EmployeeService.TeamMember> team() {
        return employees.team();
    }

    @GetMapping("/{id}/job")
    JobService.Details job(@PathVariable UUID id) {
        return jobs.get(id);
    }

    @PostMapping("/{id}/job")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changeJob(@PathVariable UUID id, @Valid @RequestBody JobRequest body) {
        jobs.change(id, body.input());
    }

    @GetMapping("/{id}/pay")
    PayService.View pay(@PathVariable UUID id) {
        return pay.get(id);
    }

    @PostMapping("/{id}/pay")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void setPay(@PathVariable UUID id, @Valid @RequestBody PayRequest body) {
        pay.set(id, body.annualCtc(), body.effectiveFrom(), body.reason());
    }

    @GetMapping("/{id}/history")
    HistoryService.View history(@PathVariable UUID id) {
        return history.get(id);
    }

    @GetMapping("/{id}/records")
    List<PersonRecordService.View> records(@PathVariable UUID id) {
        return personRecords.list(id);
    }

    @PostMapping("/{id}/records/{kind}")
    @ResponseStatus(HttpStatus.CREATED)
    Saved addRecord(@PathVariable UUID id, @PathVariable PersonRecord.Kind kind,
            @Valid @RequestBody RecordRequest body) {
        return new Saved(personRecords.add(id, kind, body.input()));
    }

    @PutMapping("/{id}/records/{recordId}")
    void updateRecord(@PathVariable UUID id, @PathVariable UUID recordId, @Valid @RequestBody RecordRequest body) {
        if (body.version() == null) {
            throw new EmployeeException("record.changed");
        }
        personRecords.update(id, recordId, body.version(), body.input());
    }

    @PostMapping("/{id}/records/{recordId}/withdraw")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void withdrawRecord(@PathVariable UUID id, @PathVariable UUID recordId) {
        personRecords.withdraw(id, recordId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    EmployeeService.Created create(@Valid @RequestBody EmployeeRequest body) {
        return employees.create(body.details(), Boolean.TRUE.equals(body.sendInvitation()));
    }

    @GetMapping("/me")
    EmployeeService.View me() {
        return employees.me();
    }

    @GetMapping("/{id}")
    EmployeeService.View get(@PathVariable UUID id) {
        return employees.get(id);
    }

    @PutMapping("/{id}")
    void update(@PathVariable UUID id, @Valid @RequestBody EmployeeRequest body) {
        if (body.version() == null) {
            throw new EmployeeException("record.changed");
        }
        employees.update(id, body.version(), body.details());
    }

    @PostMapping(value = "/{id}/photo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void uploadPhoto(@PathVariable UUID id, @RequestParam("file") MultipartFile file) throws IOException {
        employees.savePhoto(id, file.getOriginalFilename(), file.getBytes());
    }

    @DeleteMapping("/{id}/photo")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void removePhoto(@PathVariable UUID id) {
        employees.removePhoto(id);
    }

    @GetMapping("/{id}/photo")
    ResponseEntity<byte[]> photo(@PathVariable UUID id) {
        return employees.photo(id)
                .map(file -> ResponseEntity.ok()
                        .contentType(MediaType.parseMediaType(file.contentType()))
                        .cacheControl(CacheControl.noStore())
                        .header("X-Content-Type-Options", "nosniff")
                        .body(file.bytes()))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/identifier-types")
    List<IdentifierService.TypeView> identifierTypes(@RequestParam(required = false) String country) {
        return identifiers.types(country);
    }

    @GetMapping("/{id}/identifiers")
    List<IdentifierService.View> identifiers(@PathVariable UUID id) {
        return identifiers.list(id);
    }

    @PutMapping("/{id}/identifiers/{country}/{type}")
    IdentifierService.Saved setIdentifier(@PathVariable UUID id, @PathVariable String country,
            @PathVariable String type, @Valid @RequestBody IdentifierRequest body) {
        return identifiers.set(id, country, type, body.value());
    }

    @GetMapping("/{id}/bank-accounts")
    List<BankAccountService.View> bankAccounts(@PathVariable UUID id) {
        return banks.list(id);
    }

    @PostMapping("/{id}/bank-accounts")
    @ResponseStatus(HttpStatus.CREATED)
    Saved addBankAccount(@PathVariable UUID id, @Valid @RequestBody BankAccountRequest body) {
        return new Saved(banks.add(id, body.details()));
    }

    @PutMapping("/{id}/bank-accounts/{accountId}")
    void updateBankAccount(@PathVariable UUID id, @PathVariable UUID accountId,
            @Valid @RequestBody BankAccountRequest body) {
        if (body.version() == null) {
            throw new EmployeeException("record.changed");
        }
        banks.update(id, accountId, body.version(), body.details());
    }

    @PutMapping("/{id}/bank-accounts/{accountId}/active")
    void switchBankAccount(@PathVariable UUID id, @PathVariable UUID accountId, @RequestBody SwitchRequest body) {
        banks.setActive(id, accountId, body.active());
    }

    @PostMapping("/{id}/bank-accounts/{accountId}/salary")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void salaryAccount(@PathVariable UUID id, @PathVariable UUID accountId) {
        banks.makeSalaryAccount(id, accountId);
    }

    @ExceptionHandler
    ProblemDetail handle(EmployeeException error) {
        var problem = ProblemDetail.forStatus(CONFLICTS.contains(error.code()) ? HttpStatus.CONFLICT
                : HttpStatus.BAD_REQUEST);
        problem.setProperty("code", error.code());
        return problem;
    }
}
