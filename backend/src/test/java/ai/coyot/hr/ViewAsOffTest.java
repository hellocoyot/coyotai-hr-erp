package ai.coyot.hr;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.coyot.hr.identity.domain.User;
import ai.coyot.hr.identity.infrastructure.UserRepository;
import ai.coyot.hr.tenancy.application.CompanyService;
import ai.coyot.hr.tenancy.application.TenantContext;
import jakarta.servlet.http.Cookie;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

/** "View as" is switched off (owner's decision, 2026-12-18): nobody can start it, and old sessions do nothing. */
class ViewAsOffTest extends IntegrationTest {

    static final String PASSWORD = "violet-harbour-42";

    @Autowired
    MockMvc mvc;
    @Autowired
    CompanyService companies;
    @Autowired
    UserRepository users;
    @Autowired
    PasswordEncoder encoder;
    @Autowired
    DataSource dataSource;
    @Autowired
    TransactionTemplate transaction;

    @Test
    void platformAdminsCannotStartViewAs() throws Exception {
        var admin = signIn(true);
        var company = companies.createCompany("Omega " + UUID.randomUUID(), null);

        mvc.perform(post("/api/platform/v1/support/sessions").cookie(admin).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"companyId\":\"%s\",\"reason\":\"Helping with the branch setup\"}".formatted(company)))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("support.off"));
        mvc.perform(post("/api/platform/v1/support/current/extend").cookie(admin).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("support.off"));
        mvc.perform(get("/api/platform/v1/support/current").cookie(admin)).andExpect(status().isNoContent());
        // Still outside every company.
        mvc.perform(get("/api/v1/organization/departments").cookie(admin)).andExpect(status().isForbidden());
    }

    @Test
    void aSessionLeftOpenFromBeforeGivesNoAccess() throws Exception {
        var adminEmail = newUser(true);
        var admin = signIn(adminEmail);
        var company = companies.createCompany("Sigma " + UUID.randomUUID(), null);
        var adminId = users.findByEmail(adminEmail).orElseThrow().getId();
        TenantContext.runAs(TenantContext.Scope.forPlatform(adminId), () -> transaction.execute(tx ->
                new JdbcTemplate(dataSource).update("insert into support_sessions"
                                + " (id, tenant_id, actor_user_id, reason, started_at, expires_at) values (?, ?, ?, ?, ?, ?)",
                        UUID.randomUUID(), company, adminId, "Left open before it was switched off",
                        Timestamp.from(Instant.now()), Timestamp.from(Instant.now().plusSeconds(3600)))));

        mvc.perform(get("/api/v1/organization/departments").cookie(admin)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/companies/mine").cookie(admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.viewAs").doesNotExist());
    }

    private Cookie signIn(boolean platformAdmin) throws Exception {
        return signIn(newUser(platformAdmin));
    }

    private String newUser(boolean platformAdmin) {
        var email = "n" + UUID.randomUUID() + "@example.test";
        var user = User.invited(email, "Test Person", platformAdmin, Instant.now());
        user.setPassword(encoder.encode(PASSWORD), Instant.now());
        users.save(user);
        return email;
    }

    private Cookie signIn(String email) throws Exception {
        return mvc.perform(post("/api/v1/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD)))
                .andExpect(status().isOk()).andReturn().getResponse().getCookie("SESSION");
    }
}
