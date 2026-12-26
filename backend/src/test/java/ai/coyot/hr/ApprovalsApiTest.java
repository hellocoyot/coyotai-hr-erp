package ai.coyot.hr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.coyot.hr.access.application.RoleService;
import ai.coyot.hr.access.domain.BuiltinRole;
import ai.coyot.hr.access.domain.ScopeType;
import ai.coyot.hr.identity.domain.User;
import ai.coyot.hr.identity.infrastructure.UserRepository;
import ai.coyot.hr.jobs.JobRunner;
import ai.coyot.hr.notification.MailService;
import ai.coyot.hr.tenancy.application.CompanyService;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import ai.coyot.hr.workflow.ApprovalFinished;
import ai.coyot.hr.workflow.ApprovalType;
import ai.coyot.hr.workflow.Approvals;
import ai.coyot.hr.workflow.OrgChart;
import ai.coyot.hr.workflow.StepDef;
import ai.coyot.hr.workflow.StepKind;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

@Import(ApprovalsApiTest.Types.class)
class ApprovalsApiTest extends IntegrationTest {

    static final String PASSWORD = "violet-harbour-42";
    static final String API = "/api/v1/approvals";
    static final String LEAVE = "test.leave";
    static final List<ApprovalFinished> FINISHED = new CopyOnWriteArrayList<>();

    /** A made-up kind of request with a condition, and a listener that records what the engine announces. */
    @TestConfiguration
    static class Types {
        @Bean
        ApprovalType testLeave() {
            return new ApprovalType(LEAVE, "Test leave", false, List.of("days"), List.of(
                    StepDef.of(StepKind.REPORTING_MANAGER),
                    new StepDef(StepKind.ROLE, "HR_MANAGER", null, null, "days", "GT", "3"),
                    StepDef.of(StepKind.COMPANY_ADMINS)));
        }

        @Bean
        ApprovalType testAlways() {
            // Only applies to long requests, so a short one is approved by itself.
            return new ApprovalType("test.long", "Test long", false, List.of("days"), List.of(
                    new StepDef(StepKind.COMPANY_ADMINS, null, null, null, "days", "GTE", "10")));
        }

        @Bean
        Listener listener() {
            return new Listener();
        }
    }

    static class Listener {
        @org.springframework.context.event.EventListener
        void on(ApprovalFinished event) {
            FINISHED.add(event);
        }
    }

    record Person(UUID id, String email, Cookie session) {
    }

    @MockitoBean
    MailService mail;
    @MockitoBean
    OrgChart chart;
    @Autowired
    MockMvc mvc;
    @Autowired
    CompanyService companies;
    @Autowired
    RoleService roleService;
    @Autowired
    Approvals approvals;
    @Autowired
    UserRepository users;
    @Autowired
    PasswordEncoder encoder;
    @Autowired
    DataSource dataSource;
    @Autowired
    TransactionTemplate transaction;
    @Autowired
    JobRunner jobs;

    UUID companyA;
    UUID companyB;
    Person adminA;
    Person adminA2;
    Person adminB;
    Person manager;
    Person hr;
    Person worker;
    Person stranger;

    @BeforeEach
    void setUp() throws Exception {
        FINISHED.clear();
        companyA = companies.createCompany("Alpha " + UUID.randomUUID(), null);
        companyB = companies.createCompany("Beta " + UUID.randomUUID(), null);
        adminA = person(companyA, true);
        adminA2 = person(companyA, true);
        adminB = person(companyB, true);
        manager = person(companyA, false);
        hr = person(companyA, false);
        worker = person(companyA, false);
        stranger = person(companyA, false);
        asUser(adminA, companyA, Set.of(Permission.ROLES_MANAGE), () -> {
            roleService.assign(companies.membershipIdOf(hr.id()).orElseThrow(), List.of(
                    new RoleService.Assignment(BuiltinRole.HR_MANAGER, null, ScopeType.COMPANY, List.of())));
            return null;
        });
        when(chart.reportingManager(worker.id())).thenReturn(Optional.of(manager.id()));
        when(chart.reportingManager(manager.id())).thenReturn(Optional.empty());
        when(chart.departmentHead(worker.id())).thenReturn(Optional.empty());
    }

    // ----- the chain walk -----

    @Test
    void aShortRequestSkipsTheStepThatOnlyAppliesToLongOnes() throws Exception {
        var id = submit(worker, 2);
        assertThat(inboxIds(manager)).containsExactly(id);
        assertThat(inboxIds(hr)).isEmpty();
        assertThat(inboxIds(adminA)).isEmpty();

        decide(manager, id, "approve", "{\"note\":\"fine\"}").andExpect(status().isNoContent());
        // Step 2 (HR) did not apply, so it goes straight to the Company admins.
        assertThat(inboxIds(manager)).isEmpty();
        assertThat(inboxIds(hr)).isEmpty();
        assertThat(inboxIds(adminA)).containsExactly(id);

        decide(adminA, id, "approve", null).andExpect(status().isNoContent());
        mvc.perform(get(API + "/mine").cookie(worker.session())).andExpect(jsonPath("$.items[0].status").value("APPROVED"));
        assertThat(FINISHED).hasSize(1);
        assertThat(FINISHED.get(0).outcome()).isEqualTo(ApprovalFinished.Outcome.APPROVED);
        assertThat(FINISHED.get(0).payload()).containsEntry("days", "2");
        assertThat(FINISHED.get(0).decidedBy()).isEqualTo(adminA.id());
        assertThat(FINISHED.get(0).subjectRef()).isEqualTo("leave-1");
    }

    @Test
    void aLongRequestAlsoGoesToTheRoleHolder() throws Exception {
        var id = submit(worker, 5);
        decide(manager, id, "approve", null).andExpect(status().isNoContent());
        assertThat(inboxIds(hr)).containsExactly(id);
        assertThat(inboxIds(adminA)).isEmpty();
        decide(hr, id, "approve", null).andExpect(status().isNoContent());
        assertThat(inboxIds(adminA)).containsExactly(id);
        assertThat(inboxIds(adminA2)).containsExactly(id);
        decide(adminA2, id, "approve", null).andExpect(status().isNoContent());
        var detail = mvc.perform(get(API + "/" + id).cookie(worker.session())).andExpect(status().isOk())
                .andExpect(jsonPath("$.request.status").value("APPROVED"))
                .andExpect(jsonPath("$.steps.length()").value(3)).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(detail, "$.events[*].action"))
                .containsExactly("SUBMITTED", "APPROVED", "APPROVED", "APPROVED");
    }

    /** Owner's rule: the same person allowed at two steps approves once; different people each approve. */
    @Test
    void oneApprovalCountsForEveryStepTheSamePersonMayDecide() throws Exception {
        when(chart.reportingManager(worker.id())).thenReturn(Optional.of(hr.id()));
        var id = submit(worker, 5);
        decide(hr, id, "approve", "{\"note\":\"fine\"}").andExpect(status().isNoContent());
        // The manager's step and the HR step are both theirs; the Company admins still have to approve.
        assertThat(FINISHED).isEmpty();
        assertThat(inboxIds(hr)).isEmpty();
        assertThat(inboxIds(adminA)).containsExactly(id);
        var detail = mvc.perform(get(API + "/" + id).cookie(worker.session())).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(detail, "$.steps[*].status")).containsExactly("APPROVED", "APPROVED", "PENDING");
        assertThat(JsonPath.<List<String>>read(detail, "$.steps[*].actedAt")).filteredOn(java.util.Objects::nonNull).hasSize(2);
        assertThat(JsonPath.<List<String>>read(detail, "$.events[*].action")).containsExactly("SUBMITTED", "APPROVED", "SAME_APPROVER");
        decide(adminA, id, "approve", null).andExpect(status().isNoContent());
        assertThat(FINISHED).hasSize(1);
        assertThat(approvals(companyA, worker, () -> approvals.approversOf(id))).containsExactlyInAnyOrder(hr.id(), adminA.id());
    }

    @Test
    void anEarlierApprovalAlsoCountsWhenSomeoneElseApprovedInBetween() throws Exception {
        when(chart.reportingManager(worker.id())).thenReturn(Optional.of(adminA.id()));
        var id = submit(worker, 5);
        decide(adminA, id, "approve", null).andExpect(status().isNoContent());
        assertThat(inboxIds(hr)).as("a different approver still has to approve").containsExactly(id);
        decide(hr, id, "approve", null).andExpect(status().isNoContent());
        assertThat(FINISHED).hasSize(1);
        assertThat(FINISHED.get(0).outcome()).isEqualTo(ApprovalFinished.Outcome.APPROVED);
        assertThat(inboxIds(adminA2)).isEmpty();
    }

    @Test
    void approvalsFromBeforeARequestWasSentBackDoNotCount() throws Exception {
        when(chart.reportingManager(worker.id())).thenReturn(Optional.of(adminA.id()));
        var id = submit(worker, 5);
        decide(adminA, id, "approve", null).andExpect(status().isNoContent());
        decide(hr, id, "send-back", "{\"note\":\"wrong days\"}").andExpect(status().isNoContent());
        asUser(worker, companyA, Set.of(), () -> {
            approvals.resubmit(id, "Leave for 4 days", null, Map.of("days", "4"));
            return null;
        });
        assertThat(inboxIds(adminA)).containsExactly(id);
        assertThat(FINISHED).isEmpty();
    }

    @Test
    void aRequestWhoseStepsAllDoNotApplyIsApprovedAtOnce() {
        var id = asUser(worker, companyA, Set.of(), () -> approvals.submit(new Approvals.Submission(
                "test.long", "Short one", null, "x-1", Map.of("days", "2"))));
        assertThat(FINISHED).hasSize(1);
        assertThat(FINISHED.get(0).requestId()).isEqualTo(id);
        assertThat(FINISHED.get(0).outcome()).isEqualTo(ApprovalFinished.Outcome.APPROVED);
    }

    @Test
    void aMissingManagerSendsTheStepToTheCompanyAdminsAndSaysSo() throws Exception {
        var id = asUser(manager, companyA, Set.of(), () -> approvals.submit(new Approvals.Submission(
                LEAVE, "No boss", null, null, Map.of("days", "1"))));
        assertThat(inboxIds(adminA)).containsExactly(id);
        mvc.perform(get(API + "/" + id).cookie(adminA.session()))
                .andExpect(jsonPath("$.steps[0].resolveNote").value("manager.missing"))
                .andExpect(jsonPath("$.events[1].action").value("TO_ADMINS"));
    }

    @Test
    void aRoleHeldOnlyByTheRequesterSendsTheStepToTheAdminsAndNamesTheRole() throws Exception {
        // The HR person is the only HR manager, so their own request has no one else to decide it.
        send(adminA, put(API + "/chains/general.request"), chain("{\"kind\":\"ROLE\",\"builtin\":\"HR_MANAGER\"}"))
                .andExpect(status().isNoContent());
        var created = send(hr, post(API + "/requests"), "{\"type\":\"general.request\",\"title\":\"My desk\"}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        var id = UUID.fromString(JsonPath.read(created, "$.id"));
        assertThat(inboxIds(adminA)).containsExactly(id);
        assertThat(inboxIds(hr)).isEmpty();
        mvc.perform(get(API + "/" + id).cookie(adminA.session()))
                .andExpect(jsonPath("$.steps[0].resolveNote").value("role.empty:b:HR_MANAGER"))
                .andExpect(jsonPath("$.events[1].action").value("TO_ADMINS"))
                .andExpect(jsonPath("$.events[1].note").value("role.empty:b:HR_MANAGER"));
    }

    // ----- deciding -----

    @Test
    void nobodyDecidesTheirOwnRequestAndStrangersCannotDecideOrSee() throws Exception {
        var id = submit(worker, 1);
        decide(worker, id, "approve", null).andExpect(status().isForbidden());
        decide(stranger, id, "approve", null).andExpect(status().isForbidden());
        decide(hr, id, "approve", null).andExpect(status().isForbidden());
        mvc.perform(get(API + "/" + id).cookie(stranger.session())).andExpect(status().isNotFound());
        mvc.perform(get(API + "/" + id).cookie(worker.session())).andExpect(status().isOk());
        mvc.perform(get(API + "/" + id).cookie(manager.session())).andExpect(status().isOk());
        // Company admins can read any request in their company.
        mvc.perform(get(API + "/" + id).cookie(adminA.session())).andExpect(status().isOk());
    }

    @Test
    void aSoleAdminCannotApproveTheirOwnGeneralRequest() throws Exception {
        // Company B has one admin and no org chart: nobody else can decide, so the request is refused up front.
        send(adminB, post(API + "/requests"), "{\"type\":\"general.request\",\"title\":\"Chair\"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("approval.no-approver"));
        mvc.perform(get(API + "/mine").cookie(adminB.session())).andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void anAdminsOwnRequestGoesToTheOtherAdmin() throws Exception {
        var created = send(adminA, post(API + "/requests"), "{\"type\":\"general.request\",\"title\":\"Chair\","
                + "\"summary\":\"A new chair\"}").andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        var id = UUID.fromString(JsonPath.read(created, "$.id"));
        assertThat(inboxIds(adminA)).isEmpty();
        assertThat(inboxIds(adminA2)).containsExactly(id);
        decide(adminA, id, "approve", null).andExpect(status().isForbidden());
        decide(adminA2, id, "approve", null).andExpect(status().isNoContent());
    }

    @Test
    void rejectingAndSendingBackNeedAReasonAndFinishTheRequest() throws Exception {
        var id = submit(worker, 2);
        decide(manager, id, "reject", null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("approval.note.required"));
        decide(manager, id, "reject", "{\"note\":\"  \"}").andExpect(status().isBadRequest());
        decide(manager, id, "reject", "{\"note\":\"Busy week\"}").andExpect(status().isNoContent());
        decide(manager, id, "approve", null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("approval.closed"));
        assertThat(FINISHED).extracting(ApprovalFinished::outcome).containsExactly(ApprovalFinished.Outcome.REJECTED);
        mvc.perform(get(API + "/" + id).cookie(worker.session()))
                .andExpect(jsonPath("$.request.status").value("REJECTED"))
                .andExpect(jsonPath("$.steps[1].status").value("SKIPPED"));
        mvc.perform(get(API + "/decided").cookie(manager.session())).andExpect(jsonPath("$.total").value(1));
        // The requester was told.
        mvc.perform(get("/api/v1/notifications").cookie(worker.session())).andExpect(jsonPath("$.items[0].title")
                .value("Your request was rejected: " + "Leave for 2 days"));
    }

    @Test
    void aRequestSentBackIsChangedAndSentAgainFromTheFirstStep() throws Exception {
        var created = send(adminA, post(API + "/requests"), "{\"type\":\"general.request\",\"title\":\"Chair\"}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        var id = UUID.fromString(JsonPath.read(created, "$.id"));
        decide(adminA2, id, "send-back", "{\"note\":\"Which room?\"}").andExpect(status().isNoContent());
        mvc.perform(get(API + "/" + id).cookie(adminA.session()))
                .andExpect(jsonPath("$.request.status").value("SENT_BACK")).andExpect(jsonPath("$.canResubmit").value(true));
        assertThat(inboxIds(adminA2)).isEmpty();
        decide(adminA2, id, "approve", null).andExpect(status().isConflict());
        // Only the requester resends.
        send(adminA2, post(API + "/" + id + "/resubmit"), "{\"title\":\"Chair for room 4\"}").andExpect(status().isForbidden());
        send(adminA, post(API + "/" + id + "/resubmit"), "{\"title\":\"Chair for room 4\"}").andExpect(status().isNoContent());
        assertThat(inboxIds(adminA2)).containsExactly(id);
        mvc.perform(get(API + "/" + id).cookie(adminA.session()))
                .andExpect(jsonPath("$.request.title").value("Chair for room 4"))
                .andExpect(jsonPath("$.request.status").value("PENDING"));
        decide(adminA2, id, "approve", null).andExpect(status().isNoContent());
    }

    @Test
    void onlyTheRequesterCancelsAndOnlyWhileOpen() throws Exception {
        var id = submit(worker, 1);
        send(manager, post(API + "/" + id + "/cancel"), "{}").andExpect(status().isForbidden());
        send(worker, post(API + "/" + id + "/cancel"), "{}").andExpect(status().isNoContent());
        send(worker, post(API + "/" + id + "/cancel"), "{}").andExpect(status().isForbidden());
        assertThat(inboxIds(manager)).isEmpty();
        assertThat(FINISHED).extracting(ApprovalFinished::outcome).containsExactly(ApprovalFinished.Outcome.CANCELLED);
    }

    @Test
    void commentsAreKeptInTheHistoryForPeopleInvolved() throws Exception {
        var id = submit(worker, 1);
        send(stranger, post(API + "/" + id + "/comment"), "{\"note\":\"hi\"}").andExpect(status().isNotFound());
        send(manager, post(API + "/" + id + "/comment"), "{\"note\":\"Can you move it a day?\"}").andExpect(status().isNoContent());
        send(worker, post(API + "/" + id + "/comment"), "{\"note\":\"   \"}").andExpect(status().isBadRequest());
        mvc.perform(get(API + "/" + id).cookie(worker.session()))
                .andExpect(jsonPath("$.events[1].action").value("COMMENT"))
                .andExpect(jsonPath("$.events[1].note").value("Can you move it a day?"));
        mvc.perform(get("/api/v1/notifications").cookie(worker.session()))
                .andExpect(jsonPath("$.items[0].title").value("New comment on: Leave for 1 days"));
    }

    @Test
    void unknownKindsAndKindsThatPeopleMayNotStartAreRefused() throws Exception {
        send(worker, post(API + "/requests"), "{\"type\":\"nope\",\"title\":\"x\"}").andExpect(status().isBadRequest());
        send(worker, post(API + "/requests"), "{\"type\":\"" + LEAVE + "\",\"title\":\"x\"}").andExpect(status().isBadRequest());
        mvc.perform(get(API + "/types").cookie(worker.session())).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].code").value("general.request"));
        mvc.perform(get(API + "/inbox")).andExpect(status().isUnauthorized());
    }

    // ----- stand-ins -----

    @Test
    void aStandInCanDecideWhileTheyAreNamedAndNotAfter() throws Exception {
        var id = submit(worker, 1);
        var today = LocalDate.now(java.time.ZoneOffset.UTC);
        send(manager, post(API + "/stand-ins"), standIn(manager, today, today.plusDays(3))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("standin.self"));
        send(manager, post(API + "/stand-ins"), standIn(stranger, today.plusDays(3), today)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("standin.dates"));
        send(manager, post(API + "/stand-ins"), standIn(adminB, today, today.plusDays(1))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("standin.person"));
        decide(stranger, id, "approve", null).andExpect(status().isForbidden());

        var made = send(manager, post(API + "/stand-ins"), standIn(stranger, today, today.plusDays(3)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        assertThat(inboxIds(stranger)).containsExactly(id);
        mvc.perform(get(API + "/stand-ins").cookie(stranger.session()))
                .andExpect(jsonPath("$.received[0].personName").value("Test Person"));
        decide(stranger, id, "approve", "{\"note\":\"covering\"}").andExpect(status().isNoContent());
        var detail = mvc.perform(get(API + "/" + id).cookie(worker.session())).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(detail, "$.events[*].action")).contains("STAND_IN");

        // A second request after the stand-in is taken away.
        var second = submit(worker, 1);
        assertThat(inboxIds(stranger)).containsExactly(second);
        send(stranger, delete(API + "/stand-ins/" + JsonPath.read(made, "$.id")), "").andExpect(status().isNotFound());
        send(manager, delete(API + "/stand-ins/" + JsonPath.read(made, "$.id")), "").andExpect(status().isNoContent());
        assertThat(inboxIds(stranger)).isEmpty();
        decide(stranger, second, "approve", null).andExpect(status().isForbidden());
    }

    // ----- reminders -----

    @Test
    void reminderAtTwoDaysAndEscalationToAdminsAtFourDaysEachHappenOnce() throws Exception {
        var id = submit(worker, 1);
        assertThat(approvals(companyA, adminA, approvals::remind)).isZero();
        backdate(id, 3);
        assertThat(approvals(companyA, adminA, approvals::remind)).isEqualTo(1);
        assertThat(approvals(companyA, adminA, approvals::remind)).isZero();
        mvc.perform(get("/api/v1/notifications").cookie(manager.session()))
                .andExpect(jsonPath("$.items[0].title").value("Reminder: waiting for your decision: Leave for 1 days"));
        assertThat(inboxIds(adminA)).isEmpty();

        backdate(id, 5);
        assertThat(approvals(companyA, adminA, approvals::remind)).isEqualTo(1);
        assertThat(approvals(companyA, adminA, approvals::remind)).isZero();
        // Now the Company admins can decide it too, and were told.
        assertThat(inboxIds(adminA)).containsExactly(id);
        mvc.perform(get("/api/v1/notifications").cookie(adminA2.session()))
                .andExpect(jsonPath("$.items[0].title").value("Waiting too long: Leave for 1 days"));
        decide(adminA, id, "approve", null).andExpect(status().isNoContent());
        // The step after is the admins' own: the same person's approval counts for it too.
        assertThat(inboxIds(adminA2)).isEmpty();
        assertThat(FINISHED).hasSize(1);
    }

    @Test
    void theReminderJobWorksThroughEveryCompany() throws Exception {
        var id = submit(worker, 1);
        backdate(id, 3);
        assertThat(jobs.runNow("workflow.reminders").status()).isEqualTo("OK");
        mvc.perform(get("/api/v1/notifications/unread-count").cookie(manager.session())).andExpect(jsonPath("$.count").value(2));
    }

    // ----- the company's own chain -----

    @Test
    void onlyThoseWhoManageWorkflowChangeChainsAndBadChainsAreRefused() throws Exception {
        mvc.perform(get(API + "/chains").cookie(worker.session())).andExpect(status().isForbidden());
        send(worker, put(API + "/chains/general.request"), chain("{\"kind\":\"COMPANY_ADMINS\"}")).andExpect(status().isForbidden());
        mvc.perform(get(API + "/chains").cookie(adminA.session())).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.type=='general.request')].customised").value(false));

        send(adminA, put(API + "/chains/general.request"), "{\"steps\":[]}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("chain.empty"));
        send(adminA, put(API + "/chains/nope"), chain("{\"kind\":\"COMPANY_ADMINS\"}")).andExpect(status().isBadRequest());
        send(adminA, put(API + "/chains/general.request"), chain("{\"kind\":\"ROLE\"}")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("chain.role"));
        send(adminA, put(API + "/chains/general.request"), chain("{\"kind\":\"ROLE\",\"builtin\":\"NOT_A_ROLE\"}"))
                .andExpect(status().isBadRequest());
        send(adminA, put(API + "/chains/general.request"), chain("{\"kind\":\"PERSON\",\"userId\":\"" + adminB.id() + "\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("chain.person"));
        send(adminA, put(API + "/chains/general.request"), chain("{\"kind\":\"COMPANY_ADMINS\",\"conditionField\":\"days\","
                + "\"conditionOp\":\"GT\",\"conditionValue\":\"3\"}")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("chain.condition"));
        send(adminA, put(API + "/chains/" + LEAVE), chain("{\"kind\":\"COMPANY_ADMINS\",\"conditionField\":\"days\","
                + "\"conditionOp\":\"GT\",\"conditionValue\":\"lots\"}")).andExpect(status().isBadRequest());
    }

    @Test
    void aCompanyCanChangeItsChainAndGoBackToTheDefault() throws Exception {
        // Worker's request goes to a named person (the HR person), then the HR role.
        send(adminA, put(API + "/chains/general.request"), "{\"steps\":[{\"kind\":\"PERSON\",\"userId\":\"" + hr.id()
                + "\"},{\"kind\":\"ROLE\",\"builtin\":\"HR_MANAGER\"}]}").andExpect(status().isNoContent());
        mvc.perform(get(API + "/chains").cookie(adminA.session()))
                .andExpect(jsonPath("$[?(@.type=='general.request')].customised").value(true))
                .andExpect(jsonPath("$[?(@.type=='general.request')].steps[0].userName").value("Test Person"));
        var created = send(worker, post(API + "/requests"), "{\"type\":\"general.request\",\"title\":\"Desk\"}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        var id = UUID.fromString(JsonPath.read(created, "$.id"));
        assertThat(inboxIds(hr)).containsExactly(id);
        assertThat(inboxIds(manager)).isEmpty();
        // Changing the chain now does not disturb the request already under way.
        send(adminA, put(API + "/chains/general.request"), chain("{\"kind\":\"COMPANY_ADMINS\"}")).andExpect(status().isNoContent());
        decide(hr, id, "approve", null).andExpect(status().isNoContent());
        // Step 2 is still the HR role, as it began, and the same person holds it: one approval counts for both.
        mvc.perform(get(API + "/" + id).cookie(worker.session())).andExpect(jsonPath("$.steps.length()").value(2))
                .andExpect(jsonPath("$.steps[1].kind").value("ROLE")).andExpect(jsonPath("$.steps[1].status").value("APPROVED"));
        mvc.perform(get(API + "/mine").cookie(worker.session())).andExpect(jsonPath("$.items[0].status").value("APPROVED"));

        send(adminA, delete(API + "/chains/general.request"), "").andExpect(status().isNoContent());
        mvc.perform(get(API + "/chains").cookie(adminA.session()))
                .andExpect(jsonPath("$[?(@.type=='general.request')].customised").value(false));
        mvc.perform(get("/api/v1/audit?entityType=Approval chain").cookie(adminA.session()))
                .andExpect(jsonPath("$.total").value(org.hamcrest.Matchers.greaterThanOrEqualTo(2)));
    }

    // ----- audit and isolation -----

    @Test
    void requestsAndDecisionsAreWrittenToTheAuditLog() throws Exception {
        var id = submit(worker, 1);
        decide(manager, id, "approve", null).andExpect(status().isNoContent());
        var log = mvc.perform(get("/api/v1/audit?entityType=Approval request").cookie(adminA.session()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(log, "$.items[*].summary"))
                .contains("Request “Leave for 1 days” sent", "Approved “Leave for 1 days”");
        assertThat(JsonPath.<List<String>>read(log, "$.items[*].actor")).contains(worker.email(), manager.email());
    }

    @Test
    void oneCompanyCannotSeeOrChangeAnotherCompaniesApprovals() throws Exception {
        var id = submit(worker, 1);
        mvc.perform(get(API + "/" + id).cookie(adminB.session())).andExpect(status().isNotFound());
        decide(adminB, id, "approve", null).andExpect(status().isNotFound());
        assertThat(inboxIds(adminB)).isEmpty();
        send(adminB, put(API + "/chains/general.request"), chain("{\"kind\":\"COMPANY_ADMINS\"}")).andExpect(status().isNoContent());
        // B's chain does not change A's.
        mvc.perform(get(API + "/chains").cookie(adminA.session()))
                .andExpect(jsonPath("$[?(@.type=='general.request')].customised").value(false));

        var jdbc = new JdbcTemplate(dataSource);
        send(manager, post(API + "/stand-ins"), standIn(stranger, LocalDate.now(java.time.ZoneOffset.UTC),
                LocalDate.now(java.time.ZoneOffset.UTC).plusDays(1))).andExpect(status().isCreated());
        for (var table : new String[] {"approval_requests", "approval_steps", "approval_events", "approval_delegations"}) {
            var mine = "select count(*) from " + table + " where tenant_id = ?";
            assertThat(inCompany(companyA, () -> jdbc.queryForObject(mine, Integer.class, companyA))).as(table).isPositive();
        }
        for (var table : new String[] {"approval_chains", "approval_chain_steps"}) {
            var mine = "select count(*) from " + table + " where tenant_id = ?";
            assertThat(inCompany(companyB, () -> jdbc.queryForObject(mine, Integer.class, companyB))).as(table).isPositive();
            inCompany(companyA, () -> {
                assertThat(jdbc.queryForObject(mine, Integer.class, companyB)).as(table).isZero();
                assertThat(jdbc.update("delete from " + table + " where tenant_id = ?", companyB)).as(table).isZero();
                return null;
            });
        }
        for (var table : new String[] {"approval_requests", "approval_steps", "approval_events", "approval_delegations"}) {
            inCompany(companyB, () -> {
                assertThat(jdbc.queryForObject("select count(*) from " + table + " where tenant_id = ?", Integer.class, companyA))
                        .as(table).isZero();
                if (!table.equals("approval_events")) { // events cannot be deleted by anyone: tested below
                    assertThat(jdbc.update("delete from " + table + " where tenant_id = ?", companyA)).as(table).isZero();
                }
                return null;
            });
        }
        // The history can be added to but not rewritten, even by the company itself.
        inCompany(companyA, () -> {
            org.junit.jupiter.api.Assertions.assertThrows(org.springframework.dao.DataAccessException.class,
                    () -> jdbc.update("delete from approval_events where tenant_id = ?", companyA));
            return null;
        });
    }

    // ----- helpers -----

    private UUID submit(Person who, int days) {
        return asUser(who, companyA, Set.of(), () -> approvals.submit(new Approvals.Submission(
                LEAVE, "Leave for " + days + " days", "Family event", "leave-1", Map.of("days", String.valueOf(days)))));
    }

    private List<UUID> inboxIds(Person who) throws Exception {
        var body = mvc.perform(get(API + "/inbox").cookie(who.session())).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        var found = new ArrayList<UUID>();
        for (String id : JsonPath.<List<String>>read(body, "$.items[*].id")) {
            found.add(UUID.fromString(id));
        }
        mvc.perform(get(API + "/inbox/count").cookie(who.session())).andExpect(jsonPath("$.count").value(found.size()));
        return found;
    }

    private ResultActions decide(Person who, UUID id, String action, String body) throws Exception {
        return send(who, post(API + "/" + id + "/" + action), body == null ? "" : body);
    }

    private void backdate(UUID id, int days) {
        var jdbc = new JdbcTemplate(dataSource);
        inCompany(companyA, () -> jdbc.update("update approval_steps set activated_at = ? where request_id = ? "
                + "and status = 'PENDING'", Timestamp.from(Instant.now().minus(days, ChronoUnit.DAYS)), id));
    }

    private <T> T approvals(UUID company, Person who, Supplier<T> work) {
        return asUser(who, company, Set.of(), work);
    }

    private String standIn(Person to, LocalDate from, LocalDate until) {
        return "{\"personId\":\"%s\",\"startsOn\":\"%s\",\"endsOn\":\"%s\"}".formatted(to.id(), from, until);
    }

    private static String chain(String... steps) {
        return "{\"steps\":[" + String.join(",", steps) + "]}";
    }

    private ResultActions send(Person who, MockHttpServletRequestBuilder request, String body) throws Exception {
        return mvc.perform(request.cookie(who.session()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private <T> T asUser(Person who, UUID company, Set<Permission> permissions, Supplier<T> work) {
        return TenantContext.runAs(new TenantContext.Scope(who.id(), company, permissions, false), work);
    }

    private <T> T inCompany(UUID company, Supplier<T> work) {
        return TenantContext.runAs(new TenantContext.Scope(null, company), () -> transaction.execute(tx -> work.get()));
    }

    private Person person(UUID company, boolean admin) throws Exception {
        var email = "w" + UUID.randomUUID() + "@example.test";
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
