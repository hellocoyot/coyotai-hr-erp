package ai.coyot.hr.employee.application;

import ai.coyot.hr.audit.AuditLog;
import ai.coyot.hr.employee.domain.EmployeeIdentifier;
import ai.coyot.hr.employee.infrastructure.EmployeeIdentifierRepository;
import ai.coyot.hr.employee.infrastructure.EmployeeRepository;
import ai.coyot.hr.privacy.FieldCipher;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/** Government ID numbers (PAN, Aadhaar and so on): checked for shape, encrypted, masked unless allowed. */
@Service
public class IdentifierService {

    static final String PURPOSE = "employee_identifiers.value";

    @Schema(name = "IdentifierType")
    public record TypeView(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String countryCode,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String code,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String label,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String hint) {
    }

    @Schema(name = "IdentifierView")
    public record View(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String countryCode,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String typeCode,
            /** The whole number, or only its last four characters when {@code masked}. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String value,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean masked) {
    }

    @Schema(name = "SameNumber")
    public record Duplicate(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID employeeId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String employeeNumber,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name) {
    }

    @Schema(name = "IdentifierSaved")
    public record Saved(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Duplicate> sameAs) {
    }

    private record Rule(Pattern pattern) {
    }

    private final EmployeeIdentifierRepository identifiers;
    private final EmployeeRepository employees;
    private final EmployeeAccess access;
    private final OrganizationLookup organization;
    private final FieldCipher cipher;
    private final AuditLog audit;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final Clock clock;

    IdentifierService(EmployeeIdentifierRepository identifiers, EmployeeRepository employees, EmployeeAccess access,
            OrganizationLookup organization, FieldCipher cipher, AuditLog audit, JdbcTemplate jdbc, TransactionTemplate transaction, Clock clock) {
        this.identifiers = identifiers;
        this.employees = employees;
        this.access = access;
        this.organization = organization;
        this.cipher = cipher;
        this.audit = audit;
        this.jdbc = jdbc;
        this.transaction = transaction;
        this.clock = clock;
    }

    /** The ID number types of a country; with no country, those of every country the company has a legal company in. */
    public List<TypeView> types(String countryCode) {
        // The names of the ID kinds are not private: any signed-in member of a company may read them (a person's own
        // profile page needs them to label their own numbers).
        if (TenantContext.current().tenantId() == null) {
            TenantContext.require(Permission.EMPLOYEE_VIEW);
        }
        var countries = countryCode != null ? List.of(countryCode.strip()) : transaction.execute(tx -> companyCountries());
        return countries.stream().flatMap(country -> jdbc.query("""
                select country_code, code, label, hint from identifier_types
                where country_code = ? order by sort_order
                """, (row, i) -> new TypeView(row.getString("country_code").strip(), row.getString("code"),
                row.getString("label"), row.getString("hint")), country).stream()).toList();
    }

    /** India when the company has no legal company yet. */
    private List<String> companyCountries() {
        var found = organization.legalEntitiesByName().values().stream().filter(OrganizationLookup.Entry::active)
                .map(e -> organization.countryOfLegalEntity(e.id()).orElse(null)).filter(java.util.Objects::nonNull)
                .map(String::strip).distinct().sorted().toList();
        return found.isEmpty() ? List.of("IN") : found;
    }

    public List<View> list(UUID employeeId) {
        return transaction.execute(tx -> {
            var employee = access.viewable(employeeId);
            var rights = access.rights(employee);
            var rows = identifiers.findByEmployeeId(employeeId).stream()
                    .sorted(java.util.Comparator.comparing(EmployeeIdentifier::getCountryCode)
                            .thenComparing(EmployeeIdentifier::getTypeCode)).toList();
            if (rights.reveal() && !rights.own() && !rows.isEmpty()) {
                audit.recordAccess("Employee", employeeId, "ID numbers of " + employee.getName());
            }
            return rows.stream().map(row -> {
                var plain = cipher.decrypt(PURPOSE, row.getValueEncrypted());
                return new View(row.getCountryCode().strip(), row.getTypeCode(),
                        rights.reveal() ? plain : FieldCipher.mask(plain), !rights.reveal());
            }).toList();
        });
    }

    /** Sets or replaces one ID number. A number another person already has is allowed, but reported. */
    public Saved set(UUID employeeId, String countryCode, String typeCode, String value) {
        var scope = TenantContext.require(Permission.EMPLOYEE_EDIT);
        var rule = rule(countryCode, typeCode);
        var plain = value == null ? "" : value.replaceAll("[\\s-]", "").toUpperCase();
        if (!rule.pattern().matcher(plain).matches()) {
            throw new EmployeeException("identifier.invalid");
        }
        var country = countryCode.strip();
        var index = cipher.fingerprint(country + ":" + typeCode, plain);
        return transaction.execute(tx -> {
            var employee = access.editable(employeeId);
            var row = identifiers.findByEmployeeIdAndCountryCodeAndTypeCode(employeeId, country, typeCode)
                    .orElseGet(() -> new EmployeeIdentifier(employeeId, country, typeCode));
            row.setValue(cipher.encrypt(PURPOSE, plain), index);
            row.touch(scope.userId(), clock.instant());
            identifiers.saveAndFlush(row);
            var same = identifiers.findByCountryCodeAndTypeCodeAndValueIndexAndEmployeeIdNot(country, typeCode, index,
                    employeeId).stream().map(EmployeeIdentifier::getEmployeeId).distinct().toList();
            return new Saved(employees.findAllById(same).stream()
                    .map(e -> new Duplicate(e.getId(), e.getEmployeeNumber(), e.getName())).toList());
        });
    }

    private Rule rule(String countryCode, String typeCode) {
        var found = jdbc.queryForList(
                "select pattern from identifier_types where country_code = ? and code = ?",
                String.class, countryCode == null ? "" : countryCode.strip(), typeCode == null ? "" : typeCode);
        if (found.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown ID number type");
        }
        return new Rule(Pattern.compile(found.get(0)));
    }
}
