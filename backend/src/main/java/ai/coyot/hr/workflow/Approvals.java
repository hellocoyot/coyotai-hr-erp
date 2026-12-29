package ai.coyot.hr.workflow;

import ai.coyot.hr.access.application.RoleLookup;
import ai.coyot.hr.audit.AuditLog;
import ai.coyot.hr.identity.application.UserDirectory;
import ai.coyot.hr.notification.Notice;
import ai.coyot.hr.notification.Notifications;
import ai.coyot.hr.tenancy.application.CompanyService;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.hibernate.id.uuid.UuidVersion7Strategy;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * The approval engine. A module sends a request with {@link #submit}; the engine walks it through the company's
 * chain, keeps the history, tells people, and announces the result with {@link ApprovalFinished}.
 */
@Service
public class Approvals {

    /** After this long a waiting step sends a reminder. */
    public static final Duration REMIND_AFTER = Duration.ofDays(2);
    /** After this long it is also moved up to the Company admins. */
    public static final Duration ESCALATE_AFTER = Duration.ofDays(4);

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final TypeReference<Map<String, String>> PAYLOAD = new TypeReference<>() {
    };
    private static final String LINK = "/approvals";

    /** What a module hands over when it sends a request. */
    public record Submission(String type, String title, String summary, String subjectRef,
            Map<String, String> payload) {
    }

    @Schema(name = "ApprovalStep")
    public record StepView(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int position,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) StepKind kind,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String status,
            String assigneeName,
            String builtin,
            String roleName,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean anyAdmin,
            /** Why the step went to Company admins, for example "manager.missing". */
            String resolveNote,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean escalated,
            String actedByName,
            Instant actedAt,
            String note,
            Instant activatedAt) {
    }

    @Schema(name = "ApprovalEvent")
    public record EventView(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant at,
            String actorName,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String action,
            String note) {
    }

    @Schema(name = "ApprovalRequest")
    public record RequestView(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String type,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String typeLabel,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String title,
            String summary,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID requesterId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String requesterName,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String status,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant createdAt,
            Instant finishedAt,
            /** The step waiting for a decision, if any. */
            StepView waitingOn,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean canDecide) {
    }

    @Schema(name = "ApprovalRequestPage")
    public record Page(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<RequestView> items,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long total) {
    }

    @Schema(name = "ApprovalDetail")
    public record Detail(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) RequestView request,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Map<String, String> payload,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<StepView> steps,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<EventView> events,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean canCancel,
            /** False for requests the app made itself, which can only be approved or rejected. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean canSendBack,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean canResubmit,
            /** True if the module that owns this kind of request lets the requester change and resend it here. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean canEditHere,
            /** What the approver has to choose from to approve; empty for most requests. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<String> choices,
            /** What was chosen, by the last person who approved. */
            String choice) {
    }

    private record Req(UUID id, String type, String title, String summary, UUID requesterId, String subjectRef,
            Map<String, String> payload, String status, int round, Instant createdAt, Instant finishedAt,
            UUID decidedBy, String choice) {
    }

    private record Step(UUID id, UUID requestId, int round, int position, StepKind kind, String builtin, UUID roleId,
            UUID assignee, boolean anyAdmin, String resolveNote, String status, Instant activatedAt, UUID actedBy,
            Instant actedAt, String note, Instant remindedAt, Instant escalatedAt) {
    }

    private record Resolution(UUID assignee, String builtin, UUID roleId, boolean anyAdmin, String note) {
    }

    private static final String REQ_COLUMNS = """
            id, type, title, summary, requester_id, subject_ref, payload::text as payload, status, round,
            created_at, finished_at, decided_by, choice\s""";
    private static final String STEP_COLUMNS = """
            id, request_id, round, position, kind, builtin, role_id, assignee_user_id, any_admin, resolve_note,
            status, activated_at, acted_by, acted_at, note, reminded_at, escalated_at\s""";

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final ApprovalChains chains;
    private final ApprovalDelegations delegations;
    private final RoleLookup roles;
    private final CompanyService company;
    private final UserDirectory users;
    private final Notifications notifications;
    private final AuditLog audit;
    private final ApplicationEventPublisher events;
    private final ObjectProvider<OrgChart> orgChart;
    private final ObjectProvider<ApprovalChoices> choices;
    private final ObjectProvider<ApprovalFacts> facts;
    private final Clock clock;

    Approvals(JdbcTemplate jdbc, TransactionTemplate transaction, ApprovalChains chains,
            ApprovalDelegations delegations, RoleLookup roles, CompanyService company, UserDirectory users,
            Notifications notifications, AuditLog audit, ApplicationEventPublisher events,
            ObjectProvider<OrgChart> orgChart, ObjectProvider<ApprovalChoices> choices,
            ObjectProvider<ApprovalFacts> facts, Clock clock) {
        this.facts = facts;
        this.jdbc = jdbc;
        this.transaction = transaction;
        this.chains = chains;
        this.delegations = delegations;
        this.roles = roles;
        this.company = company;
        this.users = users;
        this.notifications = notifications;
        this.audit = audit;
        this.events = events;
        this.orgChart = orgChart;
        this.choices = choices;
        this.clock = clock;
    }

    // ===== sending (called by modules) =====

    /** Sends a new request for approval. The signed-in person is the requester. Returns the request's id. */
    public UUID submit(Submission submission) {
        var scope = signedIn();
        return submit(scope.tenantId(), scope.userId(), submission);
    }

    /**
     * Sends a request for someone else, for work done by the system with no one signed in (a job). The company is the
     * one the job is running in; {@code requesterUserId} is the person the request is about and who may withdraw it.
     */
    public UUID submitFor(UUID requesterUserId, Submission submission) {
        var scope = TenantContext.current();
        if (scope.tenantId() == null || requesterUserId == null) {
            throw new org.springframework.security.access.AccessDeniedException("No company or requester");
        }
        return submit(scope.tenantId(), requesterUserId, submission);
    }

    private UUID submit(UUID tenantId, UUID requesterUserId, Submission submission) {
        var type = chains.type(submission.type());
        checkText(submission.title(), submission.summary());
        var id = UuidVersion7Strategy.INSTANCE.generateUuid(null);
        var now = clock.instant();
        var payload = submission.payload() == null ? Map.<String, String>of() : submission.payload();
        return transaction.execute(tx -> {
            jdbc.update("""
                    insert into approval_requests (id, tenant_id, type, title, summary, requester_id, subject_ref,
                                                   payload, status, round, created_at, updated_at)
                    values (?, ?, ?, ?, ?, ?, ?, ?::jsonb, 'PENDING', 1, ?, ?)
                    """, id, tenantId, type.code(), submission.title().strip(), blankToNull(submission.summary()),
                    requesterUserId, submission.subjectRef(), JSON.writeValueAsString(payload),
                    Timestamp.from(now), Timestamp.from(now));
            event(id, null, requesterUserId, "SUBMITTED", null);
            audit.record("CREATE", "Approval request", id, "Request “" + submission.title().strip() + "” sent");
            start(request(id), true);
            return id;
        });
    }

    /** After the request was sent back: the requester changes it and sends it again from the first step. */
    public void resubmit(UUID id, String title, String summary, Map<String, String> payload) {
        var scope = signedIn();
        checkText(title, summary);
        transaction.executeWithoutResult(tx -> {
            var current = lock(id);
            if (!current.requesterId().equals(scope.userId()) || !current.status().equals("SENT_BACK")) {
                throw new WorkflowException("approval.not-allowed");
            }
            var next = payload == null ? current.payload() : payload;
            jdbc.update("""
                    update approval_requests set title = ?, summary = ?, payload = ?::jsonb, status = 'PENDING',
                        choice = null, round = round + 1, updated_at = ? where id = ?
                    """, title.strip(), blankToNull(summary), JSON.writeValueAsString(next),
                    Timestamp.from(clock.instant()), id);
            event(id, null, scope.userId(), "RESUBMITTED", null);
            audit.record("UPDATE", "Approval request", id, "Request “" + title.strip() + "” sent again");
            start(request(id), true);
        });
    }

    // ===== deciding =====

    /** @param choice one of the request's {@link ApprovalChoices}; {@code null} when it has none */
    public void approve(UUID id, String note, String choice) {
        decide(id, note, "APPROVED", blankToNull(choice));
    }

    public void reject(UUID id, String note) {
        decide(id, requireNote(note), "REJECTED", null);
    }

    public void sendBack(UUID id, String note) {
        decide(id, requireNote(note), "SENT_BACK", null);
    }

    private void decide(UUID id, String note, String action, String choice) {
        var me = signedIn().userId();
        checkNote(note);
        transaction.executeWithoutResult(tx -> {
            var req = lock(id);
            if (!req.status().equals("PENDING")) {
                throw new WorkflowException("approval.closed");
            }
            var step = currentStep(req).orElseThrow(() -> new WorkflowException("approval.closed"));
            var acting = acting(me);
            if (!canAct(step, req, acting)) {
                throw new WorkflowException("approval.not-allowed");
            }
            if (action.equals("SENT_BACK")) {
                requireReturnable(req);
            }
            if (action.equals("APPROVED")) {
                var offered = choices(req);
                if (offered.isEmpty() ? choice != null : choice == null || !offered.contains(choice)) {
                    throw new WorkflowException("approval.choice");
                }
                jdbc.update("update approval_requests set choice = ? where id = ?", choice, id);
            }
            var now = clock.instant();
            var stepStatus = action.equals("APPROVED") ? "APPROVED" : "REJECTED";
            jdbc.update("update approval_steps set status = ?, acted_by = ?, acted_at = ?, note = ? where id = ?",
                    stepStatus, me, Timestamp.from(now), blankToNull(note), step.id());
            event(id, step.id(), me, action, blankToNull(note));
            noteStandIn(step, req, me, acting);
            audit.record("UPDATE", "Approval request", id, switch (action) {
                case "APPROVED" -> "Approved “" + req.title() + "”" + (choice == null ? "" : ", choice " + choice);
                case "REJECTED" -> "Rejected “" + req.title() + "”";
                default -> "Sent back “" + req.title() + "”";
            });
            switch (action) {
                case "APPROVED" -> {
                    var next = nextWaiting(req);
                    while (next.isPresent() && activate(req, next.get(), false)) {
                        next = nextWaiting(req);
                    }
                    if (next.isEmpty()) {
                        finish(req, "APPROVED", me, note);
                    }
                }
                case "REJECTED" -> finish(req, "REJECTED", me, note);
                default -> {
                    skipOpenSteps(req);
                    jdbc.update("update approval_requests set status = 'SENT_BACK', updated_at = ? where id = ?",
                            Timestamp.from(now), id);
                    tell(req.requesterId(), "approval.decided", req, name(me), "sent back", note);
                }
            }
        });
    }

    private List<String> choices(Req req) {
        return choices.stream().filter(c -> c.type().equals(req.type())).findFirst()
                .map(c -> c.choices(req.subjectRef())).orElse(List.of());
    }

    /** Only the requester, and only before it is finished (or while it is sent back). */
    public void cancel(UUID id) {
        var me = signedIn().userId();
        transaction.executeWithoutResult(tx -> {
            var req = lock(id);
            if (!req.requesterId().equals(me) || !(req.status().equals("PENDING") || req.status().equals("SENT_BACK"))) {
                throw new WorkflowException("approval.not-allowed");
            }
            requireReturnable(req);
            event(id, null, me, "CANCELLED", null);
            audit.record("UPDATE", "Approval request", id, "Cancelled “" + req.title() + "”");
            skipOpenSteps(req);
            finish(req, "CANCELLED", me, null);
        });
    }

    private void requireReturnable(Req req) {
        if (chains.type(req.type()).decideOnly()) {
            throw new WorkflowException("approval.decide-only");
        }
    }

    /** The status (PENDING, SENT_BACK, APPROVED, ...) of each of these requests in the current company. */
    public Map<UUID, String> statuses(Collection<UUID> ids) {
        var out = new HashMap<UUID, String>();
        transaction.executeWithoutResult(tx -> ids.forEach(id -> {
            if (id != null) {
                jdbc.queryForList("select status from approval_requests where id = ?", String.class, id)
                        .forEach(status -> out.put(id, status));
            }
        }));
        return out;
    }

    /** The module that sent an open request brings what the approver sees up to date. */
    public void refresh(UUID id, Map<String, String> payload) {
        transaction.executeWithoutResult(tx -> jdbc.update(
                "update approval_requests set payload = ?::jsonb where id = ? and status in ('PENDING', 'SENT_BACK')",
                JSON.writeValueAsString(payload), id));
    }

    /** Withdraws an open request on the system's own initiative (a job found it out of date). */
    public void cancelBySystem(UUID id) {
        transaction.executeWithoutResult(tx -> {
            var req = lock(id);
            if (!(req.status().equals("PENDING") || req.status().equals("SENT_BACK"))) {
                return;
            }
            event(id, null, req.requesterId(), "CANCELLED", null);
            audit.record("UPDATE", "Approval request", id, "Withdrawn by the system: “" + req.title() + "”");
            skipOpenSteps(req);
            finish(req, "CANCELLED", req.requesterId(), null);
        });
    }

    public void comment(UUID id, String text) {
        var me = signedIn().userId();
        if (text == null || text.isBlank()) {
            throw new WorkflowException("approval.note.required");
        }
        checkNote(text);
        transaction.executeWithoutResult(tx -> {
            var req = request(id);
            if (!canSee(req, me)) {
                throw new WorkflowException("approval.missing");
            }
            event(id, null, me, "COMMENT", text.strip());
            var told = new LinkedHashSet<UUID>();
            told.add(req.requesterId());
            currentStep(req).ifPresent(step -> told.addAll(recipients(step, req)));
            told.remove(me);
            told.forEach(user -> tell(user, "approval.comment", req, name(me), null, text.strip()));
        });
    }

    // ===== reading =====

    /** What is waiting for the signed-in person (or for someone they stand in for). */
    public Page inbox(int page, int size) {
        var me = signedIn().userId();
        return transaction.execute(tx -> {
            var acting = acting(me);
            var waiting = pendingRequests().stream()
                    .filter(pair -> canAct(pair.step(), pair.req(), acting))
                    .sorted(Comparator.comparing((Pending p) -> p.step().activatedAt()).thenComparing(p -> p.req().id()))
                    .toList();
            var from = Math.min(waiting.size(), page * size);
            var slice = waiting.subList(from, Math.min(waiting.size(), from + size));
            return new Page(views(slice.stream().map(Pending::req).toList(), acting, me), waiting.size());
        });
    }

    public long inboxCount() {
        var me = signedIn().userId();
        return transaction.execute(tx -> {
            var acting = acting(me);
            return pendingRequests().stream().filter(pair -> canAct(pair.step(), pair.req(), acting)).count();
        });
    }

    /** Requests the signed-in person sent. */
    public Page mine(int page, int size) {
        var me = signedIn().userId();
        return transaction.execute(tx -> {
            var total = jdbc.queryForObject("select count(*) from approval_requests where requester_id = ?",
                    Long.class, me);
            var found = jdbc.query("select " + REQ_COLUMNS + """
                     from approval_requests where requester_id = ?
                    order by created_at desc, id desc limit ? offset ?""", (rs, i) -> req(rs), me, size,
                    (long) page * size);
            return new Page(views(found, acting(me), me), total == null ? 0 : total);
        });
    }

    /** Requests the signed-in person has decided before. */
    public Page decidedByMe(int page, int size) {
        var me = signedIn().userId();
        return transaction.execute(tx -> {
            var where = """
                     from approval_requests where id in (
                        select request_id from approval_events
                        where actor_id = ? and action in ('APPROVED', 'REJECTED', 'SENT_BACK'))""";
            var total = jdbc.queryForObject("select count(*)" + where, Long.class, me);
            var found = jdbc.query("select " + REQ_COLUMNS + where
                    + " order by updated_at desc, id desc limit ? offset ?", (rs, i) -> req(rs), me, size,
                    (long) page * size);
            return new Page(views(found, acting(me), me), total == null ? 0 : total);
        });
    }

    public Detail detail(UUID id) {
        var me = signedIn().userId();
        return transaction.execute(tx -> {
            var req = request(id);
            if (!canSee(req, me)) {
                throw new WorkflowException("approval.missing");
            }
            var acting = acting(me);
            var names = new HashMap<UUID, String>();
            var steps = jdbc.query("select " + STEP_COLUMNS + """
                     from approval_steps where request_id = ? and round = ? order by position""",
                    (rs, i) -> step(rs), id, req.round());
            var eventRows = jdbc.query("select at, actor_id, action, note from approval_events where request_id = ? "
                    + "order by at, id", (rs, i) -> new Object[] {rs.getTimestamp(1).toInstant(),
                            rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4)}, id);
            var roleNames = roleNames();
            var ids = new HashSet<UUID>();
            steps.forEach(s -> {
                add(ids, s.assignee());
                add(ids, s.actedBy());
            });
            eventRows.forEach(e -> add(ids, (UUID) e[1]));
            add(ids, req.requesterId());
            users.byId(ids).forEach((key, person) -> names.put(key, person.fullName()));
            var type = chains.type(req.type());
            var editable = type.startable();
            var view = views(List.of(req), acting, me).get(0);
            return new Detail(view, shown(req),
                    steps.stream().map(s -> stepView(s, names, roleNames)).toList(),
                    eventRows.stream().map(e -> new EventView((Instant) e[0], e[1] == null ? null : names.get(e[1]),
                            (String) e[2], (String) e[3])).toList(),
                    !type.decideOnly() && req.requesterId().equals(me)
                            && (req.status().equals("PENDING") || req.status().equals("SENT_BACK")),
                    !type.decideOnly() && view.canDecide(),
                    req.requesterId().equals(me) && req.status().equals("SENT_BACK") && editable, editable,
                    choices(req), req.choice());
        });
    }

    /** What the request was sent with and, while it is open, what its module says about it now. */
    private Map<String, String> shown(Req req) {
        var out = new java.util.LinkedHashMap<>(req.payload());
        if (req.status().equals("PENDING") || req.status().equals("SENT_BACK")) {
            facts.stream().filter(f -> f.type().equals(req.type()))
                    .forEach(f -> out.putAll(f.facts(req.subjectRef())));
        }
        return out;
    }

    /** Everyone who approved a step of this request. */
    public List<UUID> approversOf(UUID id) {
        return transaction.execute(tx -> jdbc.queryForList(
                "select distinct actor_id from approval_events where request_id = ? and action = 'APPROVED' and actor_id is not null",
                UUID.class, id));
    }

    /** The people of the company, for choosing a stand-in or a named approver. */
    public List<Person> people() {
        signedIn();
        var ids = company.activeUserIds();
        var found = users.byId(ids);
        return ids.stream().filter(found::containsKey).map(id -> new Person(id, found.get(id).fullName())).toList();
    }

    public record Person(UUID id, String name) {
    }

    // ===== reminders (run by the scheduled job, once per company) =====

    /** Sends reminders and moves long-waiting steps up to the Company admins. Returns how many it touched. */
    public int remind() {
        return transaction.execute(tx -> {
            var now = clock.instant();
            var touched = 0;
            for (var pair : pendingRequests()) {
                var step = pair.step();
                var req = pair.req();
                var waited = Duration.between(step.activatedAt(), now);
                var days = String.valueOf(Math.max(1, waited.toDays()));
                if (waited.compareTo(REMIND_AFTER) >= 0 && step.remindedAt() == null) {
                    jdbc.update("update approval_steps set reminded_at = ? where id = ?", Timestamp.from(now), step.id());
                    event(req.id(), step.id(), null, "REMINDED", null);
                    for (var user : recipients(step, req)) {
                        notifications.send(new Notice(user, "approval.reminder", Map.of("title", req.title(),
                                "requester", name(req.requesterId()), "days", days), LINK));
                    }
                    touched++;
                }
                if (waited.compareTo(ESCALATE_AFTER) >= 0 && step.escalatedAt() == null) {
                    jdbc.update("update approval_steps set escalated_at = ? where id = ?", Timestamp.from(now), step.id());
                    event(req.id(), step.id(), null, "ESCALATED", null);
                    for (var admin : roles.companyAdmins()) {
                        if (!admin.equals(req.requesterId())) {
                            notifications.send(new Notice(admin, "approval.escalated", Map.of("title", req.title(),
                                    "requester", name(req.requesterId()), "days", days), LINK));
                        }
                    }
                    touched++;
                }
            }
            return touched;
        });
    }

    // ===== inside the engine =====

    private record Pending(Req req, Step step) {
    }

    /** Starts (or restarts) a request: builds this round's steps and activates the first. */
    private void start(Req req, boolean firstStepMustHaveSomeone) {
        var defs = chains.effective(req.type(), place(req.requesterId()), req.subjectRef()).stream().filter(d -> ApprovalChains.applies(d, req.payload())).toList();
        if (defs.isEmpty()) {
            event(req.id(), null, null, "AUTO_APPROVED", null);
            finish(req, "APPROVED", null, null);
            return;
        }
        var position = 1;
        for (var def : defs) {
            jdbc.update("""
                    insert into approval_steps (id, tenant_id, request_id, round, position, kind, builtin, role_id,
                                                assignee_user_id, status)
                    values (?, ?, ?, ?, ?, ?, ?, ?, ?, 'WAITING')
                    """, UuidVersion7Strategy.INSTANCE.generateUuid(null), TenantContext.current().tenantId(),
                    req.id(), req.round(), position++, def.kind().name(), def.builtin(), def.roleId(), def.userId());
        }
        activate(req, nextWaiting(req).orElseThrow(), firstStepMustHaveSomeone);
    }

    /**
     * Makes a step the one that waits. Returns true when it is approved already: someone who approved an earlier step of
     * this round may decide this one too, and one approval by the same person counts for both (owner's rule).
     */
    private boolean activate(Req req, Step step, boolean mustHaveSomeone) {
        var resolution = resolve(step, req.requesterId());
        var now = clock.instant();
        jdbc.update("""
                update approval_steps set status = 'PENDING', activated_at = ?, assignee_user_id = ?, builtin = ?,
                    role_id = ?, any_admin = ?, resolve_note = ? where id = ?
                """, Timestamp.from(now), resolution.assignee(), resolution.builtin(), resolution.roleId(),
                resolution.anyAdmin(), resolution.note(), step.id());
        var active = step(step.id());
        var who = recipients(active, req);
        if (who.isEmpty()) {
            if (mustHaveSomeone) {
                throw new WorkflowException("approval.no-approver");
            }
            event(req.id(), step.id(), null, "NO_APPROVER", null);
            return false;
        }
        if (resolution.note() != null) {
            event(req.id(), step.id(), null, "TO_ADMINS", resolution.note());
        }
        if (approvedAlready(req, active)) {
            return true;
        }
        for (var user : who) {
            tell(user, "approval.requested", req, name(req.requesterId()), null, null);
        }
        return false;
    }

    private boolean approvedAlready(Req req, Step step) {
        var earlier = jdbc.queryForList("""
                select acted_by from approval_steps where request_id = ? and round = ? and status = 'APPROVED'
                order by acted_at desc, position desc""", UUID.class, req.id(), req.round());
        // Where the approver also picks a choice, only the latest approval was given for the choice that stands.
        var counts = choices(req).isEmpty() ? new LinkedHashSet<>(earlier) : new LinkedHashSet<>(earlier.stream().limit(1).toList());
        counts.retainAll(company.activeUserIds());
        for (var person : counts) {
            var acting = acting(person);
            if (canAct(step, req, acting)) {
                jdbc.update("update approval_steps set status = 'APPROVED', acted_by = ?, acted_at = ? where id = ?",
                        person, Timestamp.from(clock.instant()), step.id());
                event(req.id(), step.id(), person, "SAME_APPROVER", null);
                noteStandIn(step, req, person, acting);
                audit.record("UPDATE", "Approval request", req.id(), "Step " + step.position() + " of “" + req.title()
                        + "” counts as approved by " + name(person) + ", who approved an earlier step");
                return true;
            }
        }
        return false;
    }

    /** When someone decided only because another person named them as a stand-in, the history says for whom. */
    private void noteStandIn(Step step, Req req, UUID who, Map<UUID, RoleLookup.Held> acting) {
        if (!matches(step, req, who, acting.get(who))) {
            acting.keySet().stream().filter(u -> !u.equals(who)).filter(u -> matches(step, req, u, acting.get(u))).findFirst()
                    .ifPresent(u -> event(req.id(), step.id(), who, "STAND_IN", name(u)));
        }
    }

    private Resolution resolve(Step step, UUID requester) {
        var active = new HashSet<>(company.activeUserIds());
        active.remove(requester);
        return switch (step.kind()) {
            case PERSON -> step.assignee() != null && active.contains(step.assignee())
                    ? new Resolution(step.assignee(), null, null, false, null) : toAdmins("person.unavailable");
            case ROLE -> {
                var holders = new HashSet<>(roles.holdersFor(step.builtin(), step.roleId(), place(requester)));
                holders.retainAll(active);
                var elsewhere = new HashSet<>(roles.holders(step.builtin(), step.roleId()));
                elsewhere.retainAll(active);
                yield holders.isEmpty() ? toAdmins(emptyRoleNote(step, elsewhere.isEmpty() ? "role.empty" : "role.elsewhere"))
                        : new Resolution(null, step.builtin(), step.roleId(), false, null);
            }
            case REPORTING_MANAGER -> person(manager(requester), active, "manager.missing");
            case MANAGERS_MANAGER -> person(manager(requester).flatMap(this::manager), active, "manager.missing");
            case DEPARTMENT_HEAD -> {
                var head = chart().flatMap(c -> c.departmentHead(requester));
                yield person(head, active, head.filter(requester::equals).isPresent() ? "head.self" : "head.missing");
            }
            case COMPANY_ADMINS -> new Resolution(null, null, null, true, null);
        };
    }

    /**
     * Says which role had no one to decide (apart from the requester), so the screen can write "no one else holds the
     * HR manager role". {@code b:} is a ready-made role, {@code c:} a role the company made. With the code
     * {@code role.elsewhere} people hold the role, but only for other parts of the company.
     */
    private String emptyRoleNote(Step step, String code) {
        if (step.builtin() != null) {
            return code + ":b:" + step.builtin();
        }
        var name = step.roleId() == null ? null : roleNames().get(step.roleId());
        if (name == null) {
            return code;
        }
        var cut = name.length() > 100 ? name.substring(0, 100) : name;
        return code + ":c:" + cut;
    }

    private Resolution person(Optional<UUID> found, Set<UUID> active, String missing) {
        return found.filter(active::contains).map(u -> new Resolution(u, null, null, false, null))
                .orElseGet(() -> toAdmins(chart().isPresent() ? missing : "org.unavailable"));
    }

    private static Resolution toAdmins(String note) {
        return new Resolution(null, null, null, true, note);
    }

    private Optional<OrgChart> chart() {
        return Optional.ofNullable(orgChart.getIfAvailable());
    }

    private Optional<RoleLookup.Place> place(UUID of) {
        return chart().flatMap(c -> c.place(of));
    }

    private Optional<UUID> manager(UUID of) {
        return chart().flatMap(c -> c.reportingManager(of));
    }

    /** Everyone who may decide this step, and their stand-ins, without the requester. */
    private Set<UUID> recipients(Step step, Req req) {
        var out = new LinkedHashSet<UUID>();
        if (step.assignee() != null) {
            out.add(step.assignee());
        }
        if (step.builtin() != null || step.roleId() != null) {
            out.addAll(roles.holdersFor(step.builtin(), step.roleId(), place(req.requesterId())));
        }
        if (step.anyAdmin() || step.escalatedAt() != null) {
            out.addAll(roles.companyAdmins());
        }
        out.addAll(delegations.standInsFor(out));
        out.remove(req.requesterId());
        out.retainAll(company.activeUserIds());
        return out;
    }

    private void finish(Req req, String status, UUID by, String note) {
        var now = clock.instant();
        skipOpenSteps(req);
        jdbc.update("""
                update approval_requests set status = ?, finished_at = ?, updated_at = ?, decided_by = ? where id = ?
                """, status, Timestamp.from(now), Timestamp.from(now), by, req.id());
        if (!status.equals("CANCELLED") || by == null || !by.equals(req.requesterId())) {
            tell(req.requesterId(), "approval.decided", req, by == null ? "" : name(by),
                    status.equals("APPROVED") ? "approved" : status.equals("REJECTED") ? "rejected" : "cancelled", note);
        }
        events.publishEvent(new ApprovalFinished(TenantContext.current().tenantId(), req.id(), req.type(),
                req.subjectRef(), ApprovalFinished.Outcome.valueOf(status), req.requesterId(), by, req.payload(),
                request(req.id()).choice()));
    }

    private void skipOpenSteps(Req req) {
        jdbc.update("update approval_steps set status = 'SKIPPED' where request_id = ? and round = ? "
                + "and status in ('WAITING', 'PENDING')", req.id(), req.round());
    }

    private void tell(UUID user, String type, Req req, String by, String decision, String note) {
        var params = new HashMap<String, String>();
        params.put("title", req.title());
        params.put("requester", name(req.requesterId()));
        params.put("summary", req.summary() == null ? "" : req.summary());
        params.put("by", by == null ? "" : by);
        params.put("decision", decision == null ? "" : decision);
        params.put("note", note == null || note.isBlank() ? "" : "“" + note.strip() + "”");
        notifications.send(new Notice(user, type, params, LINK));
    }

    // ----- who may do what -----

    /** The person plus anyone who named them as a stand-in today, with what each holds. */
    private Map<UUID, RoleLookup.Held> acting(UUID me) {
        var people = new LinkedHashSet<UUID>();
        people.add(me);
        people.addAll(delegations.actingFor(me));
        var out = new HashMap<UUID, RoleLookup.Held>();
        people.forEach(p -> out.put(p, roles.heldBy(List.of(p))));
        return out;
    }

    private boolean canAct(Step step, Req req, Map<UUID, RoleLookup.Held> acting) {
        return step.status().equals("PENDING") && req.status().equals("PENDING")
                && acting.entrySet().stream().anyMatch(e -> matches(step, req, e.getKey(), e.getValue()));
    }

    private boolean matches(Step step, Req req, UUID user, RoleLookup.Held held) {
        if (user.equals(req.requesterId())) {
            return false;
        }
        return user.equals(step.assignee())
                || held.holds(step.builtin(), step.roleId(), () -> place(req.requesterId()))
                || ((step.anyAdmin() || step.escalatedAt() != null) && held.companyAdmin());
    }

    /** The requester, anyone who could decide a step of it, anyone who acted on it, and Company admins. */
    private boolean canSee(Req req, UUID me) {
        if (req.requesterId().equals(me)) {
            return true;
        }
        var acting = acting(me);
        if (acting.values().stream().anyMatch(RoleLookup.Held::companyAdmin)) {
            return true;
        }
        var acted = jdbc.queryForObject("select count(*) from approval_events where request_id = ? and actor_id = ?",
                Long.class, req.id(), me);
        if (acted != null && acted > 0) {
            return true;
        }
        return jdbc.query("select " + STEP_COLUMNS + " from approval_steps where request_id = ?",
                (rs, i) -> step(rs), req.id()).stream()
                .anyMatch(s -> acting.entrySet().stream().anyMatch(e -> matches(s, req, e.getKey(), e.getValue())));
    }

    // ----- reading rows -----

    private List<Pending> pendingRequests() {
        var out = new ArrayList<Pending>();
        for (var req : jdbc.query("select " + REQ_COLUMNS + " from approval_requests where status = 'PENDING'",
                (rs, i) -> req(rs))) {
            currentStep(req).ifPresent(step -> out.add(new Pending(req, step)));
        }
        return out;
    }

    private Optional<Step> currentStep(Req req) {
        return jdbc.query("select " + STEP_COLUMNS + """
                 from approval_steps where request_id = ? and round = ? and status = 'PENDING'
                order by position limit 1""", (rs, i) -> step(rs), req.id(), req.round()).stream().findFirst();
    }

    private Optional<Step> nextWaiting(Req req) {
        return jdbc.query("select " + STEP_COLUMNS + """
                 from approval_steps where request_id = ? and round = ? and status = 'WAITING'
                order by position limit 1""", (rs, i) -> step(rs), req.id(), req.round()).stream().findFirst();
    }

    private Step step(UUID id) {
        return jdbc.queryForObject("select " + STEP_COLUMNS + " from approval_steps where id = ?",
                (rs, i) -> step(rs), id);
    }

    private Req request(UUID id) {
        return jdbc.query("select " + REQ_COLUMNS + " from approval_requests where id = ?", (rs, i) -> req(rs), id)
                .stream().findFirst().orElseThrow(() -> new WorkflowException("approval.missing"));
    }

    private Req lock(UUID id) {
        return jdbc.query("select " + REQ_COLUMNS + " from approval_requests where id = ? for update",
                (rs, i) -> req(rs), id).stream().findFirst().orElseThrow(() -> new WorkflowException("approval.missing"));
    }

    private static Req req(ResultSet rs) throws SQLException {
        return new Req(rs.getObject("id", UUID.class), rs.getString("type"), rs.getString("title"),
                rs.getString("summary"), rs.getObject("requester_id", UUID.class), rs.getString("subject_ref"),
                JSON.readValue(rs.getString("payload"), PAYLOAD), rs.getString("status"), rs.getInt("round"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("finished_at") == null ? null : rs.getTimestamp("finished_at").toInstant(),
                rs.getObject("decided_by", UUID.class), rs.getString("choice"));
    }

    private static Step step(ResultSet rs) throws SQLException {
        return new Step(rs.getObject("id", UUID.class), rs.getObject("request_id", UUID.class), rs.getInt("round"),
                rs.getInt("position"), StepKind.valueOf(rs.getString("kind")), rs.getString("builtin"),
                rs.getObject("role_id", UUID.class), rs.getObject("assignee_user_id", UUID.class),
                rs.getBoolean("any_admin"), rs.getString("resolve_note"), rs.getString("status"),
                instant(rs, "activated_at"), rs.getObject("acted_by", UUID.class), instant(rs, "acted_at"),
                rs.getString("note"), instant(rs, "reminded_at"), instant(rs, "escalated_at"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        var value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }

    private List<RequestView> views(List<Req> found, Map<UUID, RoleLookup.Held> acting, UUID me) {
        if (found.isEmpty()) {
            return List.of();
        }
        var ids = new HashSet<UUID>();
        var current = new HashMap<UUID, Step>();
        for (var req : found) {
            ids.add(req.requesterId());
            currentStep(req).ifPresent(step -> {
                current.put(req.id(), step);
                add(ids, step.assignee());
            });
        }
        var names = new HashMap<UUID, String>();
        users.byId(ids).forEach((key, person) -> names.put(key, person.fullName()));
        var roleNames = roleNames();
        return found.stream().map(req -> {
            var step = current.get(req.id());
            return new RequestView(req.id(), req.type(), chains.type(req.type()).label(), req.title(), req.summary(),
                    req.requesterId(), names.getOrDefault(req.requesterId(), ""), req.status(), req.createdAt(),
                    req.finishedAt(), step == null ? null : stepView(step, names, roleNames),
                    step != null && canAct(step, req, acting));
        }).toList();
    }

    private StepView stepView(Step s, Map<UUID, String> names, Map<UUID, String> roleNames) {
        return new StepView(s.position(), s.kind(), s.status(), s.assignee() == null ? null : names.get(s.assignee()),
                s.builtin(), s.roleId() == null ? null : roleNames.get(s.roleId()), s.anyAdmin(), s.resolveNote(),
                s.escalatedAt() != null, s.actedBy() == null ? null : names.get(s.actedBy()), s.actedAt(), s.note(),
                s.activatedAt());
    }

    private Map<UUID, String> roleNames() {
        var out = new HashMap<UUID, String>();
        roles.choices().stream().filter(c -> c.roleId() != null).forEach(c -> out.put(c.roleId(), c.name()));
        return out;
    }

    private void event(UUID request, UUID step, UUID actor, String action, String note) {
        jdbc.update("""
                insert into approval_events (id, tenant_id, request_id, step_id, at, actor_id, action, note)
                values (?, ?, ?, ?, ?, ?, ?, ?)
                """, UuidVersion7Strategy.INSTANCE.generateUuid(null), TenantContext.current().tenantId(), request,
                step, Timestamp.from(clock.instant()), actor, action, note);
    }

    private String name(UUID user) {
        var person = users.byId(List.of(user)).get(user);
        return person == null ? "" : person.fullName();
    }

    private static void add(Collection<UUID> ids, UUID id) {
        if (id != null) {
            ids.add(id);
        }
    }

    private static TenantContext.Scope signedIn() {
        var scope = TenantContext.current();
        if (scope.userId() == null || scope.tenantId() == null) {
            throw new org.springframework.security.access.AccessDeniedException("Not signed in to a company");
        }
        return scope;
    }

    private static void checkText(String title, String summary) {
        if (title == null || title.isBlank() || title.strip().length() > 200
                || (summary != null && summary.strip().length() > 2000)) {
            throw new WorkflowException("approval.text");
        }
    }

    private static void checkNote(String note) {
        if (note != null && note.strip().length() > 2000) {
            throw new WorkflowException("approval.text");
        }
    }

    private static String requireNote(String note) {
        if (note == null || note.isBlank()) {
            throw new WorkflowException("approval.note.required");
        }
        return note;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
