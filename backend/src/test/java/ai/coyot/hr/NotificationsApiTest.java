package ai.coyot.hr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.coyot.hr.identity.domain.User;
import ai.coyot.hr.identity.infrastructure.UserRepository;
import ai.coyot.hr.jobs.JobRunner;
import ai.coyot.hr.notification.MailService;
import ai.coyot.hr.notification.Notice;
import ai.coyot.hr.notification.Notifications;
import ai.coyot.hr.tenancy.application.CompanyService;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

class NotificationsApiTest extends IntegrationTest {

    static final String PASSWORD = "violet-harbour-42";
    static final String API = "/api/v1/notifications";
    static final String TYPE = "general.message";

    @MockitoBean
    MailService mail;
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
    @Autowired
    Notifications notifications;
    @Autowired
    JobRunner jobs;

    UUID companyA;
    UUID companyB;
    Person adminA;
    Person plainA;
    Person adminB;

    record Person(UUID id, String email, Cookie session) {
    }

    @BeforeEach
    void setUp() throws Exception {
        companyA = companies.createCompany("Alpha " + UUID.randomUUID(), null);
        companyB = companies.createCompany("Beta " + UUID.randomUUID(), null);
        adminA = person(companyA, true);
        plainA = person(companyA, false);
        adminB = person(companyB, true);
    }

    @Test
    void aMessageReachesThePersonAndOnlyThem() throws Exception {
        sendTo(companyA, plainA, "Leave approved", "Your leave on 5 Jan was approved.", "/approvals/1");
        mvc.perform(get(API + "/unread-count").cookie(plainA.session())).andExpect(jsonPath("$.count").value(1));
        mvc.perform(get(API + "/unread-count").cookie(adminA.session())).andExpect(jsonPath("$.count").value(0));
        var page = mvc.perform(get(API).cookie(plainA.session())).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.unread").value(1))
                .andExpect(jsonPath("$.items[0].title").value("Leave approved"))
                .andExpect(jsonPath("$.items[0].body").value("Your leave on 5 Jan was approved."))
                .andExpect(jsonPath("$.items[0].link").value("/approvals/1"))
                .andExpect(jsonPath("$.items[0].read").value(false)).andReturn();
        String id = JsonPath.read(page.getResponse().getContentAsString(), "$.items[0].id");

        // Someone else cannot read or mark it.
        send(adminA.session(), post(API + "/" + id + "/read"), "{}").andExpect(status().isNotFound());
        mvc.perform(get(API + "/unread-count").cookie(plainA.session())).andExpect(jsonPath("$.count").value(1));
        send(plainA.session(), post(API + "/" + id + "/read"), "{}").andExpect(status().isNoContent());
        mvc.perform(get(API + "/unread-count").cookie(plainA.session())).andExpect(jsonPath("$.count").value(0));
        mvc.perform(get(API).param("unreadOnly", "true").cookie(plainA.session())).andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void markAllReadClearsTheBell() throws Exception {
        for (var i = 0; i < 3; i++) {
            sendTo(companyA, plainA, "Note " + i, "x", null);
        }
        mvc.perform(get(API + "/unread-count").cookie(plainA.session())).andExpect(jsonPath("$.count").value(3));
        send(plainA.session(), post(API + "/read-all"), "{}").andExpect(status().isNoContent());
        mvc.perform(get(API + "/unread-count").cookie(plainA.session())).andExpect(jsonPath("$.count").value(0));
        mvc.perform(get(API).cookie(plainA.session())).andExpect(jsonPath("$.total").value(3));
    }

    @Test
    void aPersonFromAnotherCompanyGetsNothing() throws Exception {
        sendTo(companyA, adminB, "Wrong company", "x", null);
        mvc.perform(get(API).cookie(adminB.session())).andExpect(jsonPath("$.total").value(0));
        verify(mail, after(300).never()).send(eq(adminB.email()), any(), any());
    }

    @Test
    void emailsFollowThePersonsChoices() throws Exception {
        sendTo(companyA, plainA, "Hello", "Body text", "/x");
        verify(mail, timeout(3000)).send(eq(plainA.email()), eq("Hello"), contains("Body text"));

        send(plainA.session(), put(API + "/preferences/" + TYPE), "{\"email\":false,\"inApp\":true}")
                .andExpect(status().isNoContent());
        sendTo(companyA, plainA, "Quiet", "No mail please", null);
        verify(mail, after(500).never()).send(eq(plainA.email()), eq("Quiet"), any());
        mvc.perform(get(API).cookie(plainA.session())).andExpect(jsonPath("$.total").value(2));

        send(plainA.session(), put(API + "/preferences/" + TYPE), "{\"email\":true,\"inApp\":false}")
                .andExpect(status().isNoContent());
        sendTo(companyA, plainA, "Mail only", "x", null);
        verify(mail, timeout(3000)).send(eq(plainA.email()), eq("Mail only"), any());
        mvc.perform(get(API).cookie(plainA.session())).andExpect(jsonPath("$.total").value(2));

        mvc.perform(get(API + "/preferences").cookie(plainA.session()))
                .andExpect(jsonPath("$[?(@.type=='general.message')].inApp").value(false))
                .andExpect(jsonPath("$[?(@.type=='general.message')].email").value(true));
        send(plainA.session(), put(API + "/preferences/nope"), "{\"email\":true,\"inApp\":true}")
                .andExpect(status().isNotFound());
    }

    @Test
    void aCompanyAdminCanChangeTheWordingAndGoBack() throws Exception {
        send(plainA.session(), put(API + "/wording/" + TYPE), "{\"subject\":\"S\",\"body\":\"B\"}")
                .andExpect(status().isForbidden());
        mvc.perform(get(API + "/wording").cookie(plainA.session())).andExpect(status().isForbidden());

        send(adminA.session(), put(API + "/wording/" + TYPE),
                "{\"subject\":\"[Sunrise] {title}\",\"body\":\"Dear colleague, {message} Thank you.\"}")
                .andExpect(status().isNoContent());
        sendTo(companyA, plainA, "Notice", "Please note.", null);
        mvc.perform(get(API).cookie(plainA.session()))
                .andExpect(jsonPath("$.items[0].title").value("[Sunrise] Notice"))
                .andExpect(jsonPath("$.items[0].body").value("Dear colleague, Please note. Thank you."));
        mvc.perform(get(API + "/wording").cookie(adminA.session()))
                .andExpect(jsonPath("$[?(@.type=='general.message')].customised").value(true));

        // Another company still has the original wording.
        sendTo(companyB, adminB, "Notice", "Please note.", null);
        mvc.perform(get(API).cookie(adminB.session())).andExpect(jsonPath("$.items[0].title").value("Notice"));

        send(adminA.session(), put(API + "/wording/" + TYPE), "{\"subject\":\"{secret}\",\"body\":\"B\"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("placeholder.unknown"));

        mvc.perform(delete(API + "/wording/" + TYPE).cookie(adminA.session()).with(csrf())).andExpect(status().isNoContent());
        sendTo(companyA, plainA, "Notice 2", "Again.", null);
        mvc.perform(get(API).cookie(plainA.session())).andExpect(jsonPath("$.items[0].title").value("Notice 2"));

        // The changes are in the company's audit log.
        mvc.perform(get("/api/v1/audit").param("entityType", "Notification message").cookie(adminA.session()))
                .andExpect(jsonPath("$.total").value(2));
    }

    @Test
    void theDatabaseKeepsEveryTableApart() throws Exception {
        sendTo(companyB, adminB, "Secret", "x", null);
        send(adminB.session(), put(API + "/preferences/" + TYPE), "{\"email\":false,\"inApp\":true}");
        send(adminB.session(), put(API + "/wording/" + TYPE), "{\"subject\":\"S\",\"body\":\"B\"}");
        var jdbc = new JdbcTemplate(dataSource);
        for (var table : new String[] {"notifications", "notification_preferences", "notification_templates"}) {
            var mine = "select count(*) from " + table + " where tenant_id = ?";
            assertThat(asCompany(companyB, () -> jdbc.queryForObject(mine, Integer.class, companyB))).as(table).isPositive();
            asCompany(companyA, () -> {
                assertThat(jdbc.queryForObject(mine, Integer.class, companyB)).as(table).isZero();
                assertThat(jdbc.update("delete from " + table + " where tenant_id = ?", companyB)).as(table).isZero();
                return null;
            });
        }
    }

    @Test
    void theCleanupJobRemovesOnlyMessagesOlderThanNinetyDays() throws Exception {
        sendTo(companyA, plainA, "Recent", "x", null);
        var jdbc = new JdbcTemplate(dataSource);
        asCompany(companyA, () -> jdbc.update("""
                insert into notifications (id, tenant_id, user_id, type, title, body, created_at)
                values (uuidv7(), ?, ?, 'general.message', 'Old', 'x', now() - interval '91 days')""",
                companyA, plainA.id()));
        mvc.perform(get(API).cookie(plainA.session())).andExpect(jsonPath("$.total").value(2));
        assertThat(jobs.runNow("notification.cleanup").status()).isEqualTo("OK");
        mvc.perform(get(API).cookie(plainA.session())).andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].title").value("Recent"));
    }

    @Test
    void signedOutPeopleAreRefused() throws Exception {
        mvc.perform(get(API)).andExpect(status().isUnauthorized());
        mvc.perform(get(API + "/unread-count")).andExpect(status().isUnauthorized());
    }

    private void sendTo(UUID company, Person to, String title, String message, String link) {
        TenantContext.runAs(new TenantContext.Scope(adminA.id(), company, Set.<Permission>of(), false), () ->
                transaction.execute(tx -> {
                    notifications.send(new Notice(to.id(), TYPE, Map.of("title", title, "message", message), link));
                    return null;
                }));
    }

    private ResultActions send(Cookie session, MockHttpServletRequestBuilder request, String body) throws Exception {
        return mvc.perform(request.cookie(session).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private <T> T asCompany(UUID companyId, Supplier<T> work) {
        return TenantContext.runAs(new TenantContext.Scope(null, companyId), () -> transaction.execute(tx -> work.get()));
    }

    private Person person(UUID company, boolean admin) throws Exception {
        var email = "n" + UUID.randomUUID() + "@example.test";
        var user = User.invited(email, "Test Person", false, Instant.now());
        user.setPassword(encoder.encode(PASSWORD), Instant.now());
        var saved = users.save(user);
        companies.addMember(company, saved.getId(), admin, null);
        var cookie = mvc.perform(post("/api/v1/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD)))
                .andExpect(status().isOk()).andReturn().getResponse().getCookie("SESSION");
        return new Person(saved.getId(), email, cookie);
    }
}
