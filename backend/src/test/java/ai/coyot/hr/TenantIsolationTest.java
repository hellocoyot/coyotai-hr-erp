package ai.coyot.hr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.coyot.hr.identity.domain.User;
import ai.coyot.hr.identity.infrastructure.UserRepository;
import ai.coyot.hr.tenancy.application.CompanyService;
import ai.coyot.hr.tenancy.application.TenantContext;
import ai.coyot.hr.tenancy.infrastructure.MembershipRepository;
import ai.coyot.hr.tenancy.infrastructure.TenantRepository;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.UUID;
import java.util.function.Supplier;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

/** Company A must never read, change or delete anything of company B. */
class TenantIsolationTest extends IntegrationTest {

    static final String PASSWORD = "violet-harbour-42";

    record Person(UUID id, String email) {
    }

    @Autowired
    MockMvc mvc;
    @Autowired
    CompanyService companies;
    @Autowired
    UserRepository users;
    @Autowired
    PasswordEncoder encoder;
    @Autowired
    MembershipRepository memberships;
    @Autowired
    TenantRepository tenants;
    @Autowired
    TransactionTemplate transaction;
    @Autowired
    DataSource dataSource;

    Person adminA;
    Person adminB;
    UUID companyA;
    UUID companyB;
    UUID membershipB;

    @BeforeEach
    void twoCompanies() {
        adminA = person();
        adminB = person();
        companyA = companies.createCompany("Alpha " + UUID.randomUUID(), null);
        companyB = companies.createCompany("Beta " + UUID.randomUUID(), null);
        companies.addMember(companyA, adminA.id(), true, null);
        membershipB = companies.addMember(companyB, adminB.id(), true, null);
    }

    // --- through the API ---

    @Test
    void anAdminSeesOnlyTheirOwnCompany() throws Exception {
        var session = signIn(adminA);
        mvc.perform(get("/api/v1/companies/mine").cookie(session))
                .andExpect(jsonPath("$.companies.length()").value(1))
                .andExpect(jsonPath("$.activeId").value(companyA.toString()));
        mvc.perform(get("/api/v1/company/members").cookie(session))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].email").value(adminA.email()));
    }

    @Test
    void anotherCompanyCannotBeChosenOrTouched() throws Exception {
        var session = signIn(adminA);
        choose(session, companyB).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/company/members/{id}/deactivate", membershipB).cookie(session).with(csrf()))
                .andExpect(status().isNotFound());
        assertThat(companies.companiesOf(adminB.id())).hasSize(1);
    }

    @Test
    void someoneInTwoCompaniesSeesOneAtATime() throws Exception {
        companies.addMember(companyB, adminA.id(), false, null);
        var session = signIn(adminA);
        choose(session, companyB).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/companies/mine").cookie(session))
                .andExpect(jsonPath("$.activeId").value(companyB.toString()));
        // Admin in A, but not in B.
        mvc.perform(get("/api/v1/company/members").cookie(session)).andExpect(status().isForbidden());
        choose(session, companyA).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/company/members").cookie(session)).andExpect(jsonPath("$.total").value(1));
    }

    @Test
    void removedMembersLoseAccessAtOnce() throws Exception {
        var staff = person();
        var membership = companies.addMember(companyA, staff.id(), true, null);
        var staffSession = signIn(staff);
        mvc.perform(get("/api/v1/company/members").cookie(staffSession)).andExpect(status().isOk());

        mvc.perform(post("/api/v1/company/members/{id}/deactivate", membership)
                .cookie(signIn(adminA)).with(csrf())).andExpect(status().isNoContent());

        mvc.perform(get("/api/v1/company/members").cookie(staffSession)).andExpect(status().isForbidden());
    }

    @Test
    void onlyPlatformAdminsCreateCompanies() throws Exception {
        mvc.perform(post("/api/platform/v1/companies").cookie(signIn(adminA)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Mine\"}"))
                .andExpect(status().isForbidden());
    }

    // --- through the repositories (both locks) ---

    @Test
    void repositoriesCannotReachAnotherCompany() {
        asCompany(companyA, () -> {
            assertThat(memberships.findById(membershipB)).isEmpty();
            assertThat(memberships.findAll()).hasSize(1);
            assertThat(tenants.findById(companyB)).isEmpty();
            memberships.findById(membershipB).ifPresent(memberships::delete);
            return null;
        });
        assertThat(companies.companiesOf(adminB.id())).hasSize(1);
    }

    // --- through plain SQL (the database lock alone) ---

    @Test
    void theDatabaseItselfRefusesAnotherCompany() {
        var jdbc = new JdbcTemplate(dataSource);
        asCompany(companyA, () -> {
            assertThat(jdbc.queryForObject("select count(*) from memberships where tenant_id = ?",
                    Integer.class, companyB)).isZero();
            assertThat(jdbc.update("update memberships set status = 'INACTIVE' where tenant_id = ?", companyB)).isZero();
            assertThat(jdbc.update("delete from memberships where tenant_id = ?", companyB)).isZero();
            assertThat(jdbc.update("update tenants set name = 'taken' where id = ?", companyB)).isZero();
            return null;
        });
        assertThatThrownBy(() -> asCompany(companyA, () -> jdbc.update("""
                insert into memberships (id, tenant_id, user_id, company_admin, status, created_at, updated_at, version)
                values (?, ?, ?, true, 'ACTIVE', now(), now(), 0)
                """, UUID.randomUUID(), companyB, adminA.id())))
                .hasStackTraceContaining("row-level security");
    }

    @Test
    void withNoCompanyChosenNothingIsVisible() {
        var jdbc = new JdbcTemplate(dataSource);
        assertThat(jdbc.queryForObject("select count(*) from memberships", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from tenants", Integer.class)).isZero();
    }

    /** Guards every future table: a tenant_id column without forced row security fails the build. */
    @Test
    void everyTableWithACompanyColumnHasForcedRowSecurity() {
        var unprotected = new JdbcTemplate(dataSource).queryForList("""
                select c.relname from pg_class c
                join pg_attribute a on a.attrelid = c.oid and a.attname = 'tenant_id' and not a.attisdropped
                where c.relkind in ('r', 'p') and c.relnamespace = 'public'::regnamespace
                  and not (c.relrowsecurity and c.relforcerowsecurity)
                """, String.class);
        assertThat(unprotected).isEmpty();
    }

    private <T> T asCompany(UUID companyId, Supplier<T> work) {
        return TenantContext.runAs(new TenantContext.Scope(null, companyId, true),
                () -> transaction.execute(tx -> work.get()));
    }

    private Person person() {
        var email = "t" + UUID.randomUUID() + "@example.test";
        var user = User.invited(email, "Test Person", false, Instant.now());
        user.setPassword(encoder.encode(PASSWORD), Instant.now());
        return new Person(users.save(user).getId(), email);
    }

    private Cookie signIn(Person person) throws Exception {
        return mvc.perform(post("/api/v1/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(person.email(), PASSWORD)))
                .andExpect(status().isOk()).andReturn().getResponse().getCookie("SESSION");
    }

    private org.springframework.test.web.servlet.ResultActions choose(Cookie session, UUID companyId)
            throws Exception {
        return mvc.perform(post("/api/v1/companies/active").cookie(session).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"companyId\":\"%s\"}".formatted(companyId)));
    }
}
