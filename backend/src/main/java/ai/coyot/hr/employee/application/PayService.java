package ai.coyot.hr.employee.application;

import ai.coyot.hr.audit.AuditLog;
import ai.coyot.hr.employee.domain.EmployeeJob;
import ai.coyot.hr.employee.domain.EmployeePay;
import ai.coyot.hr.employee.infrastructure.EmployeeJobRepository;
import ai.coyot.hr.employee.infrastructure.EmployeePayRepository;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.privacy.FieldCipher;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Currency;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Agreed pay: the annual cost to company (CTC), with the day it takes effect. Full salary structures come with payroll
 * in Phase 3. The amount is encrypted, shown only to people allowed to see sensitive values (and the person
 * themself), and every look by someone else is logged. The currency is the legal entity's, never typed.
 */
@Service
public class PayService {

    static final String PURPOSE = "employee_pay.annual_ctc";
    static final BigDecimal LARGEST = new BigDecimal("999999999999");

    @Schema(name = "PayEntry")
    public record Entry(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate validFrom,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String currency,
            /** The amount, or empty when {@code masked}. */
            String annualCtc,
            /** The annual amount divided by 12, rounded to the currency's smallest unit; empty when masked. */
            String monthly) {
    }

    @Schema(name = "PayView")
    public record View(
            /** Pay in force today (or empty: none agreed yet). */
            Entry current,
            /** The next agreed change that has not started yet. */
            Entry upcoming,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean masked,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean canSet) {
    }

    private final EmployeePayRepository pay;
    private final EmployeeJobRepository jobs;
    private final EmployeeAccess access;
    private final OrganizationLookup organization;
    private final FieldCipher cipher;
    private final AuditLog audit;
    private final TransactionTemplate transaction;
    private final Clock clock;

    PayService(EmployeePayRepository pay, EmployeeJobRepository jobs, EmployeeAccess access,
            OrganizationLookup organization, FieldCipher cipher, AuditLog audit, TransactionTemplate transaction,
            Clock clock) {
        this.pay = pay;
        this.jobs = jobs;
        this.access = access;
        this.organization = organization;
        this.cipher = cipher;
        this.audit = audit;
        this.transaction = transaction;
        this.clock = clock;
    }

    public View get(UUID employeeId) {
        return transaction.execute(tx -> {
            var employee = access.viewable(employeeId);
            var rights = access.rights(employee);
            var rows = pay.findByEmployeeIdOrderByValidFromAsc(employeeId);
            var today = LocalDate.now(clock);
            var current = rows.stream().filter(r -> r.appliesOn(today)).findFirst();
            var upcoming = rows.stream().filter(r -> r.getValidFrom().isAfter(today)).findFirst();
            if (rights.reveal() && !rights.own() && (current.isPresent() || upcoming.isPresent())) {
                audit.recordAccess("Employee", employeeId, "pay of " + employee.getName());
            }
            return new View(current.map(r -> entry(r, rights.reveal())).orElse(null),
                    upcoming.map(r -> entry(r, rights.reveal())).orElse(null), !rights.reveal(), rights.edit());
        });
    }

    /** Agrees pay from {@code effectiveFrom}. The same start date as an existing row corrects that row. */
    public void set(UUID employeeId, BigDecimal annualCtc, LocalDate effectiveFrom, String reason) {
        var scope = TenantContext.require(Permission.EMPLOYEE_EDIT);
        if (effectiveFrom == null || effectiveFrom.isBefore(JobService.EARLIEST)
                || effectiveFrom.isAfter(LocalDate.now(clock).plusYears(JobService.MAX_YEARS_AHEAD))) {
            throw new EmployeeException("pay.date");
        }
        if (annualCtc == null || annualCtc.signum() <= 0 || annualCtc.compareTo(LARGEST) > 0) {
            throw new EmployeeException("pay.amount");
        }
        try {
            transaction.executeWithoutResult(tx -> {
                access.editable(employeeId);
                var currency = currencyOn(employeeId, effectiveFrom);
                var digits = Math.max(0, Currency.getInstance(currency).getDefaultFractionDigits());
                if (annualCtc.stripTrailingZeros().scale() > digits) {
                    throw new EmployeeException("pay.amount");
                }
                var amount = annualCtc.setScale(digits, RoundingMode.UNNECESSARY);
                var rows = pay.findByEmployeeIdOrderByValidFromAsc(employeeId);
                var sameDay = rows.stream().filter(r -> r.getValidFrom().equals(effectiveFrom)).findFirst();
                var before = rows.stream().filter(r -> r.getValidFrom().isBefore(effectiveFrom))
                        .reduce((first, second) -> second);
                var next = rows.stream().filter(r -> r.getValidFrom().isAfter(effectiveFrom)).findFirst();
                var row = sameDay.orElseGet(() -> new EmployeePay(employeeId, effectiveFrom));
                if (sameDay.isEmpty()) {
                    before.ifPresent(previous -> {
                        previous.setValidTo(effectiveFrom.minusDays(1));
                        previous.touch(scope.userId(), clock.instant());
                        pay.saveAndFlush(previous); // the old open row must be closed before the new one is added
                    });
                    row.setValidTo(next.map(n -> n.getValidFrom().minusDays(1)).orElse(null));
                }
                row.setAnnualCtcEncrypted(cipher.encrypt(PURPOSE, amount.toPlainString()));
                row.setCurrency(currency);
                row.setReason(reason == null || reason.isBlank() ? null : reason.strip());
                row.touch(scope.userId(), clock.instant());
                pay.saveAndFlush(row);
            });
        } catch (DataIntegrityViolationException e) {
            throw new EmployeeException("record.changed");
        }
    }

    /** The currency of the legal entity in the job that applies on that day (or the first job, if it starts later). */
    private String currencyOn(UUID employeeId, LocalDate day) {
        var rows = jobs.findByEmployeeIdOrderByValidFromAsc(employeeId);
        var job = rows.stream().filter(r -> !r.getValidFrom().isAfter(day)).reduce((first, second) -> second)
                .or(() -> rows.stream().findFirst()).map(EmployeeJob::getLegalEntityId)
                .orElseThrow(() -> new EmployeeException("pay.needs-job"));
        return organization.currencyOfLegalEntity(job).orElseThrow(() -> new EmployeeException("pay.needs-job"));
    }

    private Entry entry(EmployeePay row, boolean reveal) {
        if (!reveal) {
            return new Entry(row.getValidFrom(), row.getCurrency(), null, null);
        }
        var annual = new BigDecimal(cipher.decrypt(PURPOSE, row.getAnnualCtcEncrypted()));
        var digits = Math.max(0, Currency.getInstance(row.getCurrency()).getDefaultFractionDigits());
        // Rounded here, once, for display only: payroll works out its own figures.
        var monthly = annual.divide(BigDecimal.valueOf(12), digits, RoundingMode.HALF_UP);
        return new Entry(row.getValidFrom(), row.getCurrency(), annual.toPlainString(), monthly.toPlainString());
    }
}
