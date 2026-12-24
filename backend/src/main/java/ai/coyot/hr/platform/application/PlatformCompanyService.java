package ai.coyot.hr.platform.application;

import ai.coyot.hr.identity.application.UserDirectory;
import ai.coyot.hr.platform.application.PlanService.Plan;
import ai.coyot.hr.tenancy.application.CompanyAdministration;
import ai.coyot.hr.tenancy.application.CompanyService;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** The only place that works across companies. Every action is recorded. */
@Service
public class PlatformCompanyService {

    public record Detail(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) CompanyAdministration.Summary company,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String planName,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<String> modules,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<CompanyAdministration.Person> people) {
    }

    public record Usage(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long active,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long suspended,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long closed,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long people,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long signedInLast30Days) {
    }

    private final CompanyService companies;
    private final CompanyAdministration administration;
    private final UserDirectory users;
    private final PlanService plans;
    private final ModuleSwitches modules;
    private final PlatformLog log;
    private final TransactionTemplate transaction;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final java.time.Clock clock;

    PlatformCompanyService(CompanyService companies, CompanyAdministration administration, UserDirectory users,
            PlanService plans, ModuleSwitches modules, PlatformLog log, TransactionTemplate transaction,
            org.springframework.jdbc.core.JdbcTemplate jdbc, java.time.Clock clock) {
        this.companies = companies;
        this.administration = administration;
        this.users = users;
        this.plans = plans;
        this.modules = modules;
        this.log = log;
        this.transaction = transaction;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    private <T> T asPlatform(UUID admin, java.util.function.Supplier<T> work) {
        return TenantContext.runAs(TenantContext.Scope.forPlatform(admin), work);
    }

    public CompanyAdministration.Found list(UUID admin, String search, String status, int page, int size) {
        return asPlatform(admin, () -> administration.search(search, status, page, size));
    }

    public Detail detail(UUID admin, UUID id) {
        return asPlatform(admin, () -> transaction.execute(tx -> {
            var company = administration.find(id).orElseThrow(() -> new PlatformException("company.missing"));
            return new Detail(company, plans.find(company.planId()).name(),
                    List.copyOf(modules.effective(id)), administration.people(id));
        }));
    }

    public List<Plan> plans(UUID admin) {
        return asPlatform(admin, () -> transaction.execute(tx -> plans.list()));
    }

    public List<String> moduleCodes(UUID admin) {
        return asPlatform(admin, () -> transaction.execute(tx -> plans.allModules()));
    }

    /** Creates the company, invites its first admin and switches on the plan's modules. */
    public UUID create(UUID admin, String name, UUID planId, Integer employeeLimit, String adminName,
            String adminEmail) {
        var plan = asPlatform(admin, () -> transaction.execute(tx -> plans.find(planId)));
        if (!plan.active()) {
            throw new PlatformException("plan.off");
        }
        var limit = employeeLimit != null ? employeeLimit : plan.employeeLimit();
        var id = asPlatform(admin, () -> companies.createCompany(name, planId, limit, admin));
        var userId = users.findOrInvite(adminEmail, adminName);
        companies.addMember(id, userId, true, admin);
        asPlatform(admin, () -> transaction.execute(tx -> {
            modules.noteBreaks(id);
            log.record(admin, "company.created", id, name.strip() + ", plan " + plan.name(), null);
            return null;
        }));
        return id;
    }

    public void update(UUID admin, UUID id, String name, UUID planId, Integer employeeLimit, Set<String> wanted,
            long version) {
        asPlatform(admin, () -> transaction.execute(tx -> {
            if (!plans.exists(planId)) {
                throw new PlatformException("plan.missing");
            }
            if (!plans.allModules().containsAll(wanted)) {
                throw new PlatformException("module.unknown");
            }
            administration.update(id, name, planId, employeeLimit, version, admin);
            modules.set(id, planId, wanted);
            modules.noteBreaks(id);
            log.record(admin, "company.updated", id, name.strip(), null);
            return null;
        }));
    }

    public void setStatus(UUID admin, UUID id, String status) {
        asPlatform(admin, () -> transaction.execute(tx -> {
            administration.setStatus(id, status, admin);
            log.record(admin, "company." + status.toLowerCase(java.util.Locale.ROOT), id, null, null);
            return null;
        }));
    }

    public UUID createPlan(UUID admin, String name, Integer limit, List<String> wanted) {
        return asPlatform(admin, () -> transaction.execute(tx -> {
            var id = plans.create(name, limit, wanted, admin);
            log.record(admin, "plan.created", null, name.strip(), null);
            return id;
        }));
    }

    public void updatePlan(UUID admin, UUID id, String name, Integer limit, List<String> wanted, long version) {
        asPlatform(admin, () -> transaction.execute(tx -> {
            plans.update(id, name, limit, wanted, version, admin);
            modules.noteBreaksOnPlan(id);
            log.record(admin, "plan.updated", null, name.strip(), null);
            return null;
        }));
    }

    public void setPlanActive(UUID admin, UUID id, boolean active) {
        asPlatform(admin, () -> transaction.execute(tx -> {
            plans.setActive(id, active, admin);
            log.record(admin, active ? "plan.on" : "plan.off", null, plans.find(id).name(), null);
            return null;
        }));
    }

    public Usage usage(UUID admin) {
        return asPlatform(admin, () -> {
            var counts = administration.counts();
            var recent = transaction.execute(tx -> jdbc.queryForObject("""
                    select count(distinct user_id) from login_events
                    where outcome = 'SUCCESS' and occurred_at > ?""", Long.class,
                    java.sql.Timestamp.from(clock.instant().minus(java.time.Duration.ofDays(30)))));
            return new Usage(counts.active(), counts.suspended(), counts.closed(), counts.people(),
                    recent == null ? 0 : recent);
        });
    }

    public PlatformLog.Entries log(UUID admin, int page, int size) {
        return asPlatform(admin, () -> transaction.execute(tx -> log.recent(page, size)));
    }

    /** Kept for other modules and tests that add someone to a company directly. */
    public UUID addMember(UUID companyId, String email, String fullName, boolean companyAdmin, UUID adminId) {
        var userId = users.findOrInvite(email, fullName);
        var membershipId = companies.addMember(companyId, userId, companyAdmin, adminId);
        asPlatform(adminId, () -> transaction.execute(tx -> {
            log.record(adminId, "company.member_added", companyId, email.strip(), null);
            return null;
        }));
        return membershipId;
    }
}
