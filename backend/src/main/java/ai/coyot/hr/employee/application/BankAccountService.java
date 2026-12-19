package ai.coyot.hr.employee.application;

import ai.coyot.hr.audit.AuditLog;
import ai.coyot.hr.employee.domain.BankAccount;
import ai.coyot.hr.employee.infrastructure.BankAccountRepository;
import ai.coyot.hr.privacy.FieldCipher;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import ai.coyot.hr.tenancy.application.Permission;

/**
 * Bank accounts for salary. Several per person, one of them the salary account. Switched off, never deleted.
 * Fields are India's (account holder, bank, account number, IFSC); other countries come with their rule packs.
 */
@Service
public class BankAccountService {

    static final String PURPOSE = "employee_bank_accounts.account";
    private static final Pattern ACCOUNT = Pattern.compile("[0-9A-Z]{6,34}");
    private static final Pattern IFSC = Pattern.compile("[A-Z]{4}0[A-Z0-9]{6}");

    public record Details(String holderName, String bankName, String accountNumber, String ifsc) {
    }

    @Schema(name = "BankAccountView")
    public record View(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long version,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String holderName,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String bankName,
            /** The whole number, or only its last four characters when {@code masked}. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String accountNumber,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean masked,
            String ifsc,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean salaryAccount,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean active) {
    }

    private final BankAccountRepository accounts;
    private final EmployeeAccess access;
    private final FieldCipher cipher;
    private final AuditLog audit;
    private final TransactionTemplate transaction;
    private final Clock clock;

    BankAccountService(BankAccountRepository accounts, EmployeeAccess access, FieldCipher cipher, AuditLog audit,
            TransactionTemplate transaction, Clock clock) {
        this.accounts = accounts;
        this.access = access;
        this.cipher = cipher;
        this.audit = audit;
        this.transaction = transaction;
        this.clock = clock;
    }

    public List<View> list(UUID employeeId) {
        return transaction.execute(tx -> {
            var employee = access.viewable(employeeId);
            var rights = access.rights(employee);
            var rows = accounts.findByEmployeeIdOrderByActiveDescCreatedAtAscIdAsc(employeeId);
            if (rights.reveal() && !rights.own() && !rows.isEmpty()) {
                audit.recordAccess("Employee", employeeId, "bank accounts of " + employee.getName());
            }
            return rows.stream().map(row -> {
                var plain = cipher.decrypt(PURPOSE, row.getAccountEncrypted());
                return new View(row.getId(), row.getVersion(), row.getHolderName(), row.getBankName(),
                        rights.reveal() ? plain : FieldCipher.mask(plain), !rights.reveal(), row.getIfsc(),
                        row.isSalaryAccount(), row.isActive());
            }).toList();
        });
    }

    /** The first active account of a person becomes the salary account on its own. */
    public UUID add(UUID employeeId, Details details) {
        var scope = TenantContext.require(Permission.EMPLOYEE_EDIT);
        var clean = clean(details, true);
        return transaction.execute(tx -> {
            access.editable(employeeId);
            var row = new BankAccount(employeeId);
            fill(row, clean);
            var first = accounts.findByEmployeeIdOrderByActiveDescCreatedAtAscIdAsc(employeeId).stream()
                    .noneMatch(BankAccount::isActive);
            row.setSalaryAccount(first);
            row.touch(scope.userId(), clock.instant());
            return accounts.saveAndFlush(row).getId();
        });
    }

    /** An empty account number keeps the number already stored. */
    public void update(UUID employeeId, UUID accountId, long version, Details details) {
        var scope = TenantContext.require(Permission.EMPLOYEE_EDIT);
        var clean = clean(details, false);
        transaction.executeWithoutResult(tx -> {
            access.editable(employeeId);
            var row = find(employeeId, accountId);
            if (row.getVersion() != version) {
                throw new EmployeeException("record.changed");
            }
            fill(row, clean);
            row.touch(scope.userId(), clock.instant());
        });
    }

    /** Switching an account off also takes the salary mark from it; mark another account to pay into it. */
    public void setActive(UUID employeeId, UUID accountId, boolean active) {
        var scope = TenantContext.require(Permission.EMPLOYEE_EDIT);
        transaction.executeWithoutResult(tx -> {
            access.editable(employeeId);
            var row = find(employeeId, accountId);
            row.setActive(active);
            if (!active) {
                row.setSalaryAccount(false);
            }
            row.touch(scope.userId(), clock.instant());
        });
    }

    public void makeSalaryAccount(UUID employeeId, UUID accountId) {
        var scope = TenantContext.require(Permission.EMPLOYEE_EDIT);
        transaction.executeWithoutResult(tx -> {
            access.editable(employeeId);
            var row = find(employeeId, accountId);
            if (!row.isActive()) {
                throw new EmployeeException("bank.inactive");
            }
            for (var other : accounts.findByEmployeeIdOrderByActiveDescCreatedAtAscIdAsc(employeeId)) {
                if (other.isSalaryAccount() && !other.getId().equals(accountId)) {
                    other.setSalaryAccount(false);
                    other.touch(scope.userId(), clock.instant());
                }
            }
            accounts.flush(); // the old one must be cleared before the new one is marked
            row.setSalaryAccount(true);
            row.touch(scope.userId(), clock.instant());
        });
    }

    private BankAccount find(UUID employeeId, UUID accountId) {
        return accounts.findById(accountId).filter(a -> a.getEmployeeId().equals(employeeId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private record Clean(String holder, String bank, String account, String ifsc) {
    }

    private static Clean clean(Details d, boolean accountRequired) {
        var holder = d.holderName() == null ? "" : d.holderName().strip();
        var bank = d.bankName() == null ? "" : d.bankName().strip();
        if (holder.isEmpty() || holder.length() > 200 || bank.isEmpty() || bank.length() > 200) {
            throw new EmployeeException("bank.invalid");
        }
        var account = d.accountNumber() == null ? "" : d.accountNumber().replaceAll("[\\s-]", "").toUpperCase();
        if (account.isEmpty() ? accountRequired : !ACCOUNT.matcher(account).matches()) {
            throw new EmployeeException("bank.account-number");
        }
        var ifsc = d.ifsc() == null ? "" : d.ifsc().strip().toUpperCase();
        if (!ifsc.isEmpty() && !IFSC.matcher(ifsc).matches()) {
            throw new EmployeeException("bank.ifsc");
        }
        return new Clean(holder, bank, account, ifsc.isEmpty() ? null : ifsc);
    }

    private void fill(BankAccount row, Clean clean) {
        row.setHolderName(clean.holder());
        row.setBankName(clean.bank());
        if (!clean.account().isEmpty()) {
            row.setAccountEncrypted(cipher.encrypt(PURPOSE, clean.account()));
        }
        row.setIfsc(clean.ifsc());
    }
}
