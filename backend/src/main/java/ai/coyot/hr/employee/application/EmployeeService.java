package ai.coyot.hr.employee.application;

import ai.coyot.hr.employee.domain.Employee;
import ai.coyot.hr.employee.domain.Employee.Gender;
import ai.coyot.hr.employee.domain.Employee.MaritalStatus;
import ai.coyot.hr.employee.domain.EmployeeJob;
import ai.coyot.hr.employee.infrastructure.EmployeeRepository;
import ai.coyot.hr.files.FileKind;
import ai.coyot.hr.files.FileStorage;
import ai.coyot.hr.organization.application.EmployeeNumbers;
import ai.coyot.hr.tenancy.application.CompanyService;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/** The employee record: personal details, photo, custom fields and the optional sign-in invitation. */
@Service
public class EmployeeService {

    static final Pattern PHONE = Pattern.compile("[0-9+()\\- ]{6,20}");
    static final Pattern EMAIL = Pattern.compile("[^@\\s]+@[^@\\s]+\\.[^@\\s]+");
    static final Set<String> BLOOD_GROUPS = Set.of("A+", "A-", "B+", "B-", "AB+", "AB-", "O+", "O-");
    static final long PHOTO_MAX_BYTES = 2L * 1024 * 1024;
    static final LocalDate OLDEST_BIRTH = LocalDate.of(1900, 1, 1);

    public record Details(String firstName, String middleName, String lastName, LocalDate dateOfBirth,
            Gender gender, String contactNumber, String personalEmail, String workEmail, String bloodGroup,
            String nationality, MaritalStatus maritalStatus, String residentialAddress, String permanentAddress,
            String emergencyContactName, String emergencyContactRelationship, String emergencyContactPhone,
            Map<String, String> customValues) {
    }

    @Schema(name = "EmployeeSummary")
    public record Summary(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String employeeNumber,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            String workEmail,
            String contactNumber,
            UUID photoFileId,
            /** From today's job; empty for a person who has no job yet. */
            String designation,
            String department,
            String branch,
            EmployeeJob.Status status,
            /** Whether the person can sign in: NONE, INVITED, ACTIVE or REMOVED. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) SignInState signIn) {
    }

    @Schema(name = "TeamMember")
    public record TeamMember(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            UUID photoFileId,
            String designation,
            String workEmail,
            String contactNumber) {
    }

    @Schema(name = "EmployeePage")
    public record Page(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Summary> items,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long total) {
    }

    @Schema(name = "EmployeeView")
    public record View(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long version,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String employeeNumber,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String firstName,
            String middleName,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String lastName,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate dateOfBirth,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Gender gender,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String contactNumber,
            String personalEmail,
            String workEmail,
            UUID photoFileId,
            String bloodGroup,
            String nationality,
            MaritalStatus maritalStatus,
            String residentialAddress,
            String permanentAddress,
            String emergencyContactName,
            String emergencyContactRelationship,
            String emergencyContactPhone,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean hasLogin,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean own,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean canEdit,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Map<String, String> customValues) {
    }

    /** What happened with the sign-in invitation: NOT_ASKED, SENT, ALREADY_MEMBER or FAILED. */
    public enum Invitation { NOT_ASKED, SENT, ALREADY_MEMBER, FAILED }

    @Schema(name = "EmployeeCreated")
    public record Created(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String employeeNumber,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Invitation invitation) {
    }

    private final EmployeeRepository employees;
    private final EmployeeAccess access;
    private final SignInFilter signIns;
    private final CustomFieldService customFields;
    private final EmployeeNumbers numbers;
    private final CompanyService companies;
    private final JobService jobs;
    private final FileStorage files;
    private final TransactionTemplate transaction;
    private final Clock clock;

    EmployeeService(EmployeeRepository employees, EmployeeAccess access, SignInFilter signIns,
            CustomFieldService customFields, EmployeeNumbers numbers, CompanyService companies, JobService jobs,
            FileStorage files, TransactionTemplate transaction, Clock clock) {
        this.employees = employees;
        this.access = access;
        this.signIns = signIns;
        this.customFields = customFields;
        this.numbers = numbers;
        this.companies = companies;
        this.jobs = jobs;
        this.files = files;
        this.transaction = transaction;
        this.clock = clock;
    }

    /** The employee list. {@code department}, {@code branch} and {@code status} match today's job. */
    public Page list(String search, UUID department, UUID branch, EmployeeJob.Status status, int page, int size) {
        return list(search, department, branch, status, null, page, size);
    }

    /** As above; {@code signIn} keeps only people in that sign-in state. */
    public Page list(String search, UUID department, UUID branch, EmployeeJob.Status status, SignInState signIn,
            int page, int size) {
        TenantContext.require(Permission.EMPLOYEE_VIEW);
        var day = access.today();
        Specification<Employee> wanted = access.reachable(Permission.EMPLOYEE_VIEW).and(matches(search));
        if (department != null || branch != null || status != null) {
            wanted = wanted.and(jobMatches(day, department, branch, status));
        }
        if (signIn != null) {
            wanted = wanted.and(signIns.matching(signIn));
        }
        var chosen = wanted;
        return transaction.execute(tx -> {
            var found = employees.findAll(chosen,
                    PageRequest.of(page, size, Sort.by(Sort.Order.asc("name").ignoreCase(), Sort.Order.asc("id"))));
            var briefs = jobs.briefs(found.getContent().stream().map(Employee::getId).toList());
            var states = signIns.states(found.getContent());
            return new Page(found.getContent().stream().map(e -> {
                var brief = briefs.get(e.getId());
                return new Summary(e.getId(), e.getEmployeeNumber(), e.getName(), e.getWorkEmail(),
                        e.getContactNumber(), e.getPhotoFileId(), brief == null ? null : brief.designation(),
                        brief == null ? null : brief.department(), brief == null ? null : brief.branch(),
                        brief == null ? null : brief.status(), states.get(e.getId()));
            }).toList(), found.getTotalElements());
        });
    }

    /** The people the list would show for these filters (the person's own reach applies), for the Excel export. */
    List<Employee> forExport(String search, UUID department, UUID branch, EmployeeJob.Status status, int most) {
        return reachable(Permission.EMPLOYEE_VIEW, search, department, branch, status, most);
    }

    /** The people {@code permission} reaches for these filters, by name, at most {@code most} of them. */
    List<Employee> reachable(Permission permission, String search, UUID department, UUID branch,
            EmployeeJob.Status status, int most) {
        return reachable(permission, search, department, branch, status, null, most);
    }

    /** As above, keeping only people in the given sign-in state. */
    List<Employee> reachable(Permission permission, String search, UUID department, UUID branch,
            EmployeeJob.Status status, SignInState signIn, int most) {
        TenantContext.require(permission);
        var day = access.today();
        Specification<Employee> wanted = access.reachable(permission).and(matches(search));
        if (department != null || branch != null || status != null) {
            wanted = wanted.and(jobMatches(day, department, branch, status));
        }
        if (signIn != null) {
            wanted = wanted.and(signIns.matching(signIn));
        }
        var chosen = wanted;
        return transaction.execute(tx -> employees.findAll(chosen,
                PageRequest.of(0, most, Sort.by(Sort.Order.asc("name").ignoreCase(), Sort.Order.asc("id")))).getContent());
    }

    /** The signed-in person's direct reports: needs no permission, being their manager is enough. */
    public List<TeamMember> team() {
        var scope = TenantContext.current();
        if (scope.tenantId() == null) {
            throw new org.springframework.security.access.AccessDeniedException("No active company");
        }
        return transaction.execute(tx -> {
            var me = employees.findByUserId(scope.userId());
            if (me.isEmpty()) {
                return List.<TeamMember>of();
            }
            var ids = jobs.directReports(me.get().getId());
            var briefs = jobs.briefs(ids);
            return employees.findAllById(ids).stream()
                    .sorted(java.util.Comparator.comparing(e -> e.getName().toLowerCase()))
                    .map(e -> new TeamMember(e.getId(), e.getName(), e.getPhotoFileId(),
                            briefs.containsKey(e.getId()) ? briefs.get(e.getId()).designation() : null,
                            e.getWorkEmail(), e.getContactNumber()))
                    .toList();
        });
    }

    /**
     * Every typed word must be in the name, the employee number or the work email, in any order: "menon anjali" finds
     * "Anjali K Menon". Signs with a meaning in SQL (% and _) are looked for as they are.
     */
    private static Specification<Employee> matches(String search) {
        var words = search == null || search.isBlank() ? new String[0] : search.strip().toLowerCase().split("\\s+");
        return (root, query, cb) -> cb.and(java.util.Arrays.stream(words).map(word -> {
            var like = "%" + word.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
            return cb.or(cb.like(cb.lower(root.get("name")), like, '\\'),
                    cb.like(cb.lower(root.get("employeeNumber")), like, '\\'),
                    cb.like(cb.lower(cb.coalesce(root.<String>get("workEmail"), "")), like, '\\'));
        }).toArray(jakarta.persistence.criteria.Predicate[]::new));
    }

    private static Specification<Employee> jobMatches(java.time.LocalDate day, UUID department, UUID branch,
            EmployeeJob.Status status) {
        return (root, query, cb) -> {
            var sub = query.subquery(Integer.class);
            var job = sub.from(EmployeeJob.class);
            var conditions = new java.util.ArrayList<jakarta.persistence.criteria.Predicate>();
            conditions.add(cb.equal(job.get("employeeId"), root.get("id")));
            conditions.add(cb.lessThanOrEqualTo(job.<java.time.LocalDate>get("validFrom"), day));
            conditions.add(cb.or(cb.isNull(job.get("validTo")),
                    cb.greaterThanOrEqualTo(job.<java.time.LocalDate>get("validTo"), day)));
            if (department != null) {
                conditions.add(cb.equal(job.get("departmentId"), department));
            }
            if (branch != null) {
                conditions.add(cb.equal(job.get("locationId"), branch));
            }
            if (status != null) {
                conditions.add(cb.equal(job.get("employmentStatus"), status));
            }
            return cb.exists(sub.select(cb.literal(1)).where(conditions.toArray(jakarta.persistence.criteria.Predicate[]::new)));
        };
    }

    public View get(UUID id) {
        return transaction.execute(tx -> view(access.viewable(id)));
    }

    /** The signed-in person's own record. */
    public View me() {
        var scope = TenantContext.current();
        return transaction.execute(tx -> {
            if (scope.tenantId() == null) {
                throw new org.springframework.security.access.AccessDeniedException("No active company");
            }
            return view(employees.findByUserId(scope.userId())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND)));
        });
    }

    public Created create(Details details, boolean sendInvitation) {
        var scope = TenantContext.require(Permission.EMPLOYEE_CREATE);
        validate(details);
        var inviteTo = blankToNull(details.workEmail()) != null ? details.workEmail().strip()
                : blankToNull(details.personalEmail());
        if (sendInvitation) {
            if (!scope.permissions().contains(Permission.MEMBERS_MANAGE)) {
                throw new EmployeeException("employee.invite-forbidden");
            }
            if (inviteTo == null) {
                throw new EmployeeException("employee.invite-needs-email");
            }
        }
        var limit = companies.employeeLimit();
        var number = numbers.next();
        Employee saved;
        try {
            saved = transaction.execute(tx -> {
                if (limit.isPresent() && employees.countCounted(access.today()) >= limit.get()) {
                    throw new EmployeeException("employee.limit-reached");
                }
                var employee = new Employee();
                employee.setEmployeeNumber(number);
                apply(employee, details);
                employee.touch(scope.userId(), clock.instant());
                return employees.saveAndFlush(employee);
            });
        } catch (DataIntegrityViolationException e) {
            throw taken(e);
        }
        var invitation = Invitation.NOT_ASKED;
        if (sendInvitation) {
            invitation = invite(saved.getId(), inviteTo, saved.getName());
        }
        return new Created(saved.getId(), saved.getEmployeeNumber(), invitation);
    }

    public void update(UUID id, long version, Details details) {
        var scope = TenantContext.require(Permission.EMPLOYEE_EDIT);
        validate(details);
        try {
            transaction.executeWithoutResult(tx -> {
                var employee = access.editable(id);
                if (employee.getVersion() != version) {
                    throw new EmployeeException("record.changed");
                }
                apply(employee, details);
                employee.touch(scope.userId(), clock.instant());
                employees.saveAndFlush(employee);
            });
        } catch (DataIntegrityViolationException e) {
            throw taken(e);
        }
    }

    public void savePhoto(UUID id, String fileName, byte[] bytes) {
        var scope = TenantContext.require(Permission.EMPLOYEE_EDIT);
        var saved = files.save("employee-photo", fileName, bytes, Set.of(FileKind.PNG, FileKind.JPEG, FileKind.WEBP),
                PHOTO_MAX_BYTES);
        UUID old;
        try {
            old = transaction.execute(tx -> {
                var employee = access.editable(id);
                var before = employee.getPhotoFileId();
                employee.setPhotoFileId(saved.id());
                employee.touch(scope.userId(), clock.instant());
                employees.saveAndFlush(employee);
                return before;
            });
        } catch (RuntimeException e) {
            files.delete(saved.id());
            throw e;
        }
        if (old != null) {
            files.delete(old);
        }
    }

    /** The signed-in person changes their own photo; no approval is needed (owner's decision, step 1.8). */
    public void saveOwnPhoto(String fileName, byte[] bytes) {
        var scope = TenantContext.current();
        var saved = files.save("employee-photo", fileName, bytes, Set.of(FileKind.PNG, FileKind.JPEG, FileKind.WEBP),
                PHOTO_MAX_BYTES);
        UUID old;
        try {
            old = transaction.execute(tx -> {
                var employee = ownRecord();
                var before = employee.getPhotoFileId();
                employee.setPhotoFileId(saved.id());
                employee.touch(scope.userId(), clock.instant());
                employees.saveAndFlush(employee);
                return before;
            });
        } catch (RuntimeException e) {
            files.delete(saved.id());
            throw e;
        }
        if (old != null) {
            files.delete(old);
        }
    }

    public void removeOwnPhoto() {
        var scope = TenantContext.current();
        var old = transaction.execute(tx -> {
            var employee = ownRecord();
            var before = employee.getPhotoFileId();
            employee.setPhotoFileId(null);
            employee.touch(scope.userId(), clock.instant());
            employees.saveAndFlush(employee);
            return before;
        });
        if (old != null) {
            files.delete(old);
        }
    }

    private Employee ownRecord() {
        var scope = TenantContext.current();
        if (scope.tenantId() == null) {
            throw new org.springframework.security.access.AccessDeniedException("No active company");
        }
        return employees.findByUserId(scope.userId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    /**
     * Checks a profile change an employee asked for: the same rules as every other save, applied to the person's
     * record as it is now. Nothing is saved.
     */
    public void checkSelfChange(Map<SelfField, String> changes) {
        transaction.executeWithoutResult(tx -> validate(withChanges(ownRecord(), changes)));
    }

    /**
     * Applies a profile change that HR approved. The approver may not hold {@code employee.edit}; the approval is
     * the permission. The person is found from {@code employeeId}, never from the signed-in user.
     */
    public void applyApprovedChange(UUID employeeId, Map<SelfField, String> changes) {
        var by = TenantContext.current().userId();
        transaction.executeWithoutResult(tx -> {
            var employee = employees.findById(employeeId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            validate(withChanges(employee, changes));
            // Only the asked-for fields change; custom fields and everything else stay as they are.
            for (var entry : changes.entrySet()) {
                var value = blankToNull(entry.getValue());
                switch (entry.getKey()) {
                    case CONTACT_NUMBER -> employee.setContactNumber(value);
                    case PERSONAL_EMAIL -> employee.setPersonalEmail(value == null ? null : value.toLowerCase());
                    case RESIDENTIAL_ADDRESS -> employee.setResidentialAddress(value);
                    case PERMANENT_ADDRESS -> employee.setPermanentAddress(value);
                    case EMERGENCY_CONTACT_NAME -> employee.setEmergencyContactName(value);
                    case EMERGENCY_CONTACT_RELATIONSHIP -> employee.setEmergencyContactRelationship(value);
                    case EMERGENCY_CONTACT_PHONE -> employee.setEmergencyContactPhone(value);
                    case MARITAL_STATUS -> employee.setMaritalStatus(value == null ? null : MaritalStatus.valueOf(value));
                    case BLOOD_GROUP -> employee.setBloodGroup(value);
                }
            }
            employee.touch(by, clock.instant());
            employees.saveAndFlush(employee);
        });
    }

    /** The personal details an employee may ask to change themselves (owner's decision, step 1.8). */
    public enum SelfField {
        CONTACT_NUMBER, PERSONAL_EMAIL, RESIDENTIAL_ADDRESS, PERMANENT_ADDRESS, EMERGENCY_CONTACT_NAME,
        EMERGENCY_CONTACT_RELATIONSHIP, EMERGENCY_CONTACT_PHONE, MARITAL_STATUS, BLOOD_GROUP
    }

    /** What the field holds now, as text ("" when empty). */
    public static String selfValue(Employee e, SelfField field) {
        var value = switch (field) {
            case CONTACT_NUMBER -> e.getContactNumber();
            case PERSONAL_EMAIL -> e.getPersonalEmail();
            case RESIDENTIAL_ADDRESS -> e.getResidentialAddress();
            case PERMANENT_ADDRESS -> e.getPermanentAddress();
            case EMERGENCY_CONTACT_NAME -> e.getEmergencyContactName();
            case EMERGENCY_CONTACT_RELATIONSHIP -> e.getEmergencyContactRelationship();
            case EMERGENCY_CONTACT_PHONE -> e.getEmergencyContactPhone();
            case MARITAL_STATUS -> e.getMaritalStatus() == null ? null : e.getMaritalStatus().name();
            case BLOOD_GROUP -> e.getBloodGroup();
        };
        return value == null ? "" : value;
    }

    /** The signed-in person's current values for the fields they may change. */
    public Map<SelfField, String> ownSelfValues() {
        return transaction.execute(tx -> {
            var employee = ownRecord();
            var out = new java.util.EnumMap<SelfField, String>(SelfField.class);
            for (var field : SelfField.values()) {
                out.put(field, selfValue(employee, field));
            }
            return out;
        });
    }

    private Details withChanges(Employee e, Map<SelfField, String> changes) {
        java.util.function.Function<SelfField, String> pick = f -> changes.containsKey(f) ? changes.get(f)
                : selfValue(e, f);
        var marital = pick.apply(SelfField.MARITAL_STATUS);
        MaritalStatus maritalStatus;
        try {
            maritalStatus = marital == null || marital.isBlank() ? null : MaritalStatus.valueOf(marital.strip());
        } catch (IllegalArgumentException ex) {
            throw new EmployeeException("employee.marital-status");
        }
        return new Details(e.getFirstName(), e.getMiddleName(), e.getLastName(), e.getDateOfBirth(), e.getGender(),
                pick.apply(SelfField.CONTACT_NUMBER), pick.apply(SelfField.PERSONAL_EMAIL), e.getWorkEmail(),
                pick.apply(SelfField.BLOOD_GROUP), e.getNationality(), maritalStatus,
                pick.apply(SelfField.RESIDENTIAL_ADDRESS), pick.apply(SelfField.PERMANENT_ADDRESS),
                pick.apply(SelfField.EMERGENCY_CONTACT_NAME), pick.apply(SelfField.EMERGENCY_CONTACT_RELATIONSHIP),
                pick.apply(SelfField.EMERGENCY_CONTACT_PHONE), CustomFieldService.read(e.getCustomValues()));
    }

    public void removePhoto(UUID id) {
        var scope = TenantContext.require(Permission.EMPLOYEE_EDIT);
        var old = transaction.execute(tx -> {
            var employee = access.editable(id);
            var before = employee.getPhotoFileId();
            employee.setPhotoFileId(null);
            employee.touch(scope.userId(), clock.instant());
            employees.saveAndFlush(employee);
            return before;
        });
        if (old != null) {
            files.delete(old);
        }
    }

    public Optional<FileStorage.Content> photo(UUID id) {
        var photoId = transaction.execute(tx -> {
            var employee = employees.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            // A manager may also see the photos of their direct reports (the team view shows them).
            if (!access.rights(employee).view() && !isMyReport(id)) {
                throw new org.springframework.security.access.AccessDeniedException(
                        "Missing permission " + Permission.EMPLOYEE_VIEW.code());
            }
            return employee.getPhotoFileId();
        });
        return photoId == null ? Optional.empty() : files.read(photoId);
    }

    private boolean isMyReport(UUID employeeId) {
        var me = employees.findByUserId(TenantContext.current().userId());
        return me.isPresent() && jobs.directReports(me.get().getId()).contains(employeeId);
    }

    private Invitation invite(UUID employeeId, String email, String fullName) {
        try {
            var invited = companies.inviteMember(email, fullName);
            transaction.executeWithoutResult(tx -> {
                var employee = employees.findById(employeeId).orElseThrow();
                employee.setUserId(invited.userId());
                employee.touch(TenantContext.current().userId(), clock.instant());
                employees.saveAndFlush(employee);
            });
            return invited.alreadyMember() ? Invitation.ALREADY_MEMBER : Invitation.SENT;
        } catch (RuntimeException e) {
            // The employee is saved; HR can invite again later. The screen explains it.
            return Invitation.FAILED;
        }
    }

    private void apply(Employee employee, Details d) {
        employee.setNames(d.firstName(), d.middleName(), d.lastName());
        employee.setDateOfBirth(d.dateOfBirth());
        employee.setGender(d.gender());
        employee.setContactNumber(d.contactNumber().strip());
        employee.setPersonalEmail(lowerOrNull(d.personalEmail()));
        employee.setWorkEmail(lowerOrNull(d.workEmail()));
        employee.setBloodGroup(blankToNull(d.bloodGroup()));
        employee.setNationality(blankToNull(d.nationality()));
        employee.setMaritalStatus(d.maritalStatus());
        employee.setResidentialAddress(blankToNull(d.residentialAddress()));
        employee.setPermanentAddress(blankToNull(d.permanentAddress()));
        employee.setEmergencyContactName(blankToNull(d.emergencyContactName()));
        employee.setEmergencyContactRelationship(blankToNull(d.emergencyContactRelationship()));
        employee.setEmergencyContactPhone(blankToNull(d.emergencyContactPhone()));
        employee.setCustomValues(customFields.clean(d.customValues(), employee.getCustomValues()));
    }

    /** The rules every save follows, whichever screen or import it comes from. */
    void validate(Details d) {
        if (blankToNull(d.firstName()) == null || blankToNull(d.lastName()) == null
                || d.firstName().strip().length() > 100 || d.lastName().strip().length() > 100
                || (d.middleName() != null && d.middleName().strip().length() > 100)) {
            throw new EmployeeException("employee.name");
        }
        if (d.dateOfBirth() == null || d.dateOfBirth().isBefore(OLDEST_BIRTH)
                || !d.dateOfBirth().isBefore(LocalDate.now(clock))) {
            throw new EmployeeException("employee.birth-date");
        }
        if (d.gender() == null) {
            throw new EmployeeException("employee.gender");
        }
        if (blankToNull(d.contactNumber()) == null || !PHONE.matcher(d.contactNumber().strip()).matches()) {
            throw new EmployeeException("employee.contact-number");
        }
        for (var email : new String[] {d.personalEmail(), d.workEmail()}) {
            if (blankToNull(email) != null && (email.strip().length() > 254 || !EMAIL.matcher(email.strip()).matches())) {
                throw new EmployeeException("employee.email");
            }
        }
        if (blankToNull(d.emergencyContactPhone()) != null && !PHONE.matcher(d.emergencyContactPhone().strip()).matches()) {
            throw new EmployeeException("employee.emergency-phone");
        }
        if (blankToNull(d.bloodGroup()) != null && !BLOOD_GROUPS.contains(d.bloodGroup().strip())) {
            throw new EmployeeException("employee.blood-group");
        }
        for (var text : new String[] {d.residentialAddress(), d.permanentAddress()}) {
            if (text != null && text.strip().length() > 500) {
                throw new EmployeeException("employee.address");
            }
        }
        for (var text : new String[] {d.nationality(), d.emergencyContactRelationship()}) {
            if (text != null && text.strip().length() > 60) {
                throw new EmployeeException("employee.too-long");
            }
        }
        if (d.emergencyContactName() != null && d.emergencyContactName().strip().length() > 200) {
            throw new EmployeeException("employee.too-long");
        }
    }

    private static EmployeeException taken(DataIntegrityViolationException e) {
        var text = String.valueOf(e.getMostSpecificCause().getMessage());
        return new EmployeeException(text.contains("employees_user") ? "employee.user-linked"
                : "employee.work-email-taken");
    }

    private View view(Employee e) {
        var rights = access.rights(e);
        return new View(e.getId(), e.getVersion(), e.getEmployeeNumber(), e.getName(), e.getFirstName(),
                e.getMiddleName(), e.getLastName(), e.getDateOfBirth(), e.getGender(), e.getContactNumber(),
                e.getPersonalEmail(), e.getWorkEmail(), e.getPhotoFileId(), e.getBloodGroup(), e.getNationality(),
                e.getMaritalStatus(), e.getResidentialAddress(), e.getPermanentAddress(),
                e.getEmergencyContactName(), e.getEmergencyContactRelationship(), e.getEmergencyContactPhone(),
                e.getUserId() != null, rights.own(), rights.edit(), CustomFieldService.read(e.getCustomValues()));
    }

    static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static String lowerOrNull(String value) {
        var text = blankToNull(value);
        return text == null ? null : text.toLowerCase();
    }
}
