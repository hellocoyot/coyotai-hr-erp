package ai.coyot.hr.employee.application;

import ai.coyot.hr.employee.domain.Employee;
import ai.coyot.hr.employee.domain.Employee.Gender;
import ai.coyot.hr.employee.domain.Employee.MaritalStatus;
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
            UUID photoFileId) {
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
    private final CustomFieldService customFields;
    private final EmployeeNumbers numbers;
    private final CompanyService companies;
    private final FileStorage files;
    private final TransactionTemplate transaction;
    private final Clock clock;

    EmployeeService(EmployeeRepository employees, EmployeeAccess access, CustomFieldService customFields,
            EmployeeNumbers numbers, CompanyService companies, FileStorage files, TransactionTemplate transaction,
            Clock clock) {
        this.employees = employees;
        this.access = access;
        this.customFields = customFields;
        this.numbers = numbers;
        this.companies = companies;
        this.files = files;
        this.transaction = transaction;
        this.clock = clock;
    }

    public Page list(String search, int page, int size) {
        TenantContext.require(Permission.EMPLOYEE_VIEW);
        var text = search == null ? "" : search.strip().toLowerCase().replace("%", "").replace("_", "");
        var like = "%" + text + "%";
        return transaction.execute(tx -> {
            var found = employees.search(like,
                    PageRequest.of(page, size, Sort.by(Sort.Order.asc("name").ignoreCase(), Sort.Order.asc("id"))));
            return new Page(found.getContent().stream().map(e -> new Summary(e.getId(), e.getEmployeeNumber(),
                    e.getName(), e.getWorkEmail(), e.getContactNumber(), e.getPhotoFileId())).toList(),
                    found.getTotalElements());
        });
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
                if (limit.isPresent() && employees.count() >= limit.get()) {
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
        var photoId = transaction.execute(tx -> access.viewable(id).getPhotoFileId());
        return photoId == null ? Optional.empty() : files.read(photoId);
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
