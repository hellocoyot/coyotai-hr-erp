package ai.coyot.hr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.coyot.hr.identity.application.AccountService;
import ai.coyot.hr.notification.MailService;
import jakarta.servlet.http.Cookie;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class LoginApiTest extends IntegrationTest {

    static final String PASSWORD = "violet-harbour-42";

    @Autowired
    MockMvc mvc;
    @Autowired
    AccountService accounts;
    @MockitoBean
    MailService mail;

    @Test
    void invitedPersonSetsAPasswordSignsInAndSignsOut() throws Exception {
        var email = newEmail();
        var token = invite(email);
        login(email, PASSWORD).andExpect(status().isUnauthorized());

        setPassword(token, PASSWORD).andExpect(status().isNoContent());
        setPassword(token, "another-good-one-7").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("link.invalid"));

        var session = signIn(email.toUpperCase());
        mvc.perform(get("/api/v1/auth/me").cookie(session))
                .andExpect(status().isOk()).andExpect(jsonPath("$.email").value(email));
        mvc.perform(get("/api/v1/auth/me/sign-ins").cookie(session))
                .andExpect(jsonPath("$[0].outcome").value("SUCCESS"));

        mvc.perform(post("/api/v1/auth/logout").cookie(session).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/auth/me").cookie(session)).andExpect(status().isUnauthorized());
    }

    @Test
    void sessionExpiresAfterTwoDaysWithoutActivity() throws Exception {
        var email = activeUser();
        signIn(email);
        var seconds = new org.springframework.jdbc.core.JdbcTemplate(dataSource).queryForObject(
                "select max(max_inactive_interval) from spring_session", Integer.class);
        assertThat(seconds).isEqualTo(2 * 24 * 60 * 60);
    }

    @Autowired
    javax.sql.DataSource dataSource;

    @Test
    void fiveWrongPasswordsLockTheAccountAndAResetUnlocksIt() throws Exception {
        var email = activeUser();
        for (int i = 0; i < 5; i++) {
            login(email, "wrong-password-" + i).andExpect(status().isUnauthorized());
        }
        login(email, PASSWORD).andExpect(status().isUnauthorized());
        verify(mail, timeout(3000)).send(eq(email), contains("locked"), anyString());

        // Move past the two-minute gap between reset emails.
        org.mockito.Mockito.clearInvocations(mail);
        forgot(email).andExpect(status().isAccepted());
        setPassword(tokenSentTo(email, "Reset"), "brand-new-secret-9").andExpect(status().isNoContent());
        login(email, "brand-new-secret-9").andExpect(status().isOk());
    }

    @Test
    void newPasswordSignsOutExistingSessions() throws Exception {
        var email = activeUser();
        var session = signIn(email);
        forgot(email);
        setPassword(tokenSentTo(email, "Reset"), "brand-new-secret-9").andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/auth/me").cookie(session)).andExpect(status().isUnauthorized());
    }

    @Test
    void commonPasswordIsRefused() throws Exception {
        setPassword(invite(newEmail()), "Password123").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("password.common"));
    }

    @Test
    void forgotPasswordDoesNotRevealWhoHasAnAccount() throws Exception {
        forgot("nobody@example.test").andExpect(status().isAccepted());
        verify(mail, after(500).never()).send(eq("nobody@example.test"), anyString(), anyString());
    }

    @Test
    void onlyPlatformAdminsCanInvite() throws Exception {
        var session = signIn(activeUser());
        mvc.perform(post("/api/platform/v1/users").cookie(session).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"x@example.test\",\"fullName\":\"X\",\"role\":\"SUPPORT\"}"))
                .andExpect(status().isForbidden());
        verify(mail, never()).send(eq("x@example.test"), any(), any());
    }

    @Test
    void requestsWithoutTheCsrfTokenAreRejected() throws Exception {
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"a@example.test\",\"password\":\"x\"}"))
                .andExpect(status().is4xxClientError())
                .andExpect(result -> assertThat(result.getResponse().getCookie("SESSION")).isNull());
    }

    private static String newEmail() {
        return "u" + UUID.randomUUID().toString().substring(0, 8) + "@example.test";
    }

    private String invite(String email) {
        accounts.invite(email, "Test Person", false);
        return tokenSentTo(email, "invited");
    }

    private String activeUser() throws Exception {
        var email = newEmail();
        setPassword(invite(email), PASSWORD).andExpect(status().isNoContent());
        return email;
    }

    private String tokenSentTo(String email, String subjectPart) {
        var text = ArgumentCaptor.forClass(String.class);
        verify(mail, timeout(3000)).send(eq(email), contains(subjectPart), text.capture());
        return text.getValue().split("#token=")[1].strip().split("\\s")[0];
    }

    private ResultActions login(String email, String password) throws Exception {
        return json("/api/v1/auth/login", "{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password));
    }

    private Cookie signIn(String email) throws Exception {
        return login(email, PASSWORD).andExpect(status().isOk()).andReturn().getResponse().getCookie("SESSION");
    }

    private ResultActions forgot(String email) throws Exception {
        return json("/api/v1/auth/password/forgot", "{\"email\":\"%s\"}".formatted(email));
    }

    private ResultActions setPassword(String token, String password) throws Exception {
        return json("/api/v1/auth/password/set", "{\"token\":\"%s\",\"password\":\"%s\"}".formatted(token, password));
    }

    private ResultActions json(String url, String body) throws Exception {
        return mvc.perform(post(url).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));
    }
}
