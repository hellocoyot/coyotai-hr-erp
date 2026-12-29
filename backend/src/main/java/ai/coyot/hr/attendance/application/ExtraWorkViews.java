package ai.coyot.hr.attendance.application;

import ai.coyot.hr.attendance.domain.AttendanceDay;
import ai.coyot.hr.attendance.domain.ExtraShift;
import ai.coyot.hr.attendance.domain.ExtraWorkEvent;
import ai.coyot.hr.attendance.domain.Punch;
import ai.coyot.hr.attendance.domain.Shift;
import ai.coyot.hr.attendance.infrastructure.ExtraShiftRepository;
import ai.coyot.hr.attendance.infrastructure.ExtraWorkEventRepository;
import ai.coyot.hr.attendance.infrastructure.PunchRepository;
import ai.coyot.hr.attendance.infrastructure.ShiftRepository;
import ai.coyot.hr.employee.application.PeopleLookup;
import ai.coyot.hr.identity.application.UserDirectory;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/** The lists and details of extra work: overtime, extra shifts and work on days off (docs/specs/2.6c-planned-extra-work.md). */
@Service
public class ExtraWorkViews {

    static final int DAYS_AHEAD = 366;
    private static final int DAYS_LISTED_BACK = 62;
    private static final int MOST_DAYS = 800;
    private static final int MOST_PER_PAGE = 100;

    /** One word for where a request stands, made of its answer, what was worked, and the confirmation. */
    @Schema(name = "ExtraWorkStatus")
    public enum Status { WAITING, ACCEPTED, DECLINED, NO_ANSWER, CANCELLED, IN_PROGRESS, MISSING_PUNCH, NOT_WORKED, WORKED,
        TO_CONFIRM, CONFIRMED, REJECTED, DAY_CHANGED }

    /** A shift with fixed hours, to choose as an extra shift. */
    @Schema(name = "ExtraShiftChoice")
    public record Choice(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalTime startTime,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalTime endTime) {
    }

    @Schema(name = "ExtraWorkView")
    public record View(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long version,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) ExtraShift.Kind kind,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Status status,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID employeeId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String employeeNumber,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String employeeName,
            /** The working day it counts for. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate date,
            /** The planned time on the branch's clock. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDateTime startsAt,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDateTime endsAt,
            UUID shiftId,
            String shiftName,
            String reason,
            /** What work on a day off earns; empty for the other kinds. */
            ExtraShift.Benefit benefit,
            String answerNote,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) ExtraShift.State state,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) ExtraShift.CountsAs countsAs,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) ExtraShift.Part part,
            /** The real hours. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int workedMinutes,
            /** The hours inside the planned time. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int countedMinutes,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int overtimeMinutes,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int overLimitMinutes,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) AttendanceDay.OvertimeStatus approvalStatus,
            /** Waits for HR here, because the person has no sign-in and so no request went out. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean forHr) {
    }

    /** {@code canAsk}: the signed-in person may ask somebody. {@code extraShifts}: the company uses extra shifts. */
    @Schema(name = "ExtraWorkPage")
    public record Page(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<View> items,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long total,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean canAsk,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean extraShifts,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Choice> shifts) {
    }

    @Schema(name = "ExtraWorkEventView")
    public record Event(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) ExtraWorkEvent.Action action,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant at,
            /** Empty when the app did it. */
            String by,
            String details,
            String note) {
    }

    @Schema(name = "ExtraWorkPunch")
    public record PunchTime(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Punch.Kind kind,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant at) {
    }

    @Schema(name = "ExtraWorkDetail")
    public record Detail(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) View work,
            String askedBy,
            /** All punches of the working day. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<PunchTime> punches,
            String timeZone,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Event> history,
            /** The request for confirmation, while it waits or after it was decided. */
            UUID approvalRequestId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean canChange,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean canCancel,
            /** The person themself, or the manager or HR for somebody without a sign-in. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean canAnswer,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean canDecide) {
    }

    private final ExtraShiftRepository extras;
    private final ExtraWorkEventRepository history;
    private final ShiftRepository shifts;
    private final PunchRepository punchRows;
    private final PunchService punches;
    private final AttendanceRules rules;
    private final PeopleLookup people;
    private final UserDirectory users;
    private final OrganizationLookup organization;
    private final TransactionTemplate transaction;
    private final Clock clock;

    ExtraWorkViews(ExtraShiftRepository extras, ExtraWorkEventRepository history, ShiftRepository shifts, PunchRepository punchRows,
            PunchService punches, AttendanceRules rules, PeopleLookup people, UserDirectory users, OrganizationLookup organization,
            TransactionTemplate transaction, Clock clock) {
        this.extras = extras;
        this.history = history;
        this.shifts = shifts;
        this.punchRows = punchRows;
        this.punches = punches;
        this.rules = rules;
        this.people = people;
        this.users = users;
        this.organization = organization;
        this.transaction = transaction;
        this.clock = clock;
    }

    /**
     * The extra work of the people the signed-in person may see, latest first. Without dates: the coming ones and the
     * last two months.
     */
    public Page page(LocalDate from, LocalDate to, ExtraShift.Kind kind, Status status, int page, int size) {
        if (page < 0 || size < 1 || size > MOST_PER_PAGE) {
            throw new AttendanceException("punch.page");
        }
        var today = organization.today(clock.instant());
        var first = from == null ? today.minusDays(DAYS_LISTED_BACK) : from;
        var last = to == null ? today.plusDays(DAYS_AHEAD) : to;
        if (last.isBefore(first) || first.plusDays(MOST_DAYS).isBefore(last)) {
            throw new AttendanceException("punch.range");
        }
        var visible = punches.visible(null, null, null);
        var canAsk = TenantContext.current().permissions().contains(Permission.ATTENDANCE_ASSIGN) || !people.myDirectReports().isEmpty();
        return transaction.execute(tx -> {
            var rows = extras.findByWorkDateBetween(first, last).stream()
                    .filter(e -> visible.isEmpty() || visible.get().contains(e.getEmployeeId()))
                    .filter(e -> (kind == null || e.getKind() == kind) && (status == null || status(e) == status)).toList();
            var all = views(rows);
            return new Page(all.stream().skip((long) page * size).limit(size).toList(), all.size(), canAsk,
                    rules.current().isExtraShifts(), choices());
        });
    }

    /** My own requests: the coming ones and the last two months, latest first. */
    public List<View> mine() {
        var me = people.myEmployeeId().orElseThrow(() -> new AttendanceException("attendance.no-record"));
        return transaction.execute(tx -> {
            var today = organization.today(clock.instant());
            return views(extras.findByEmployeeIdAndWorkDateBetween(me, today.minusDays(DAYS_LISTED_BACK), today.plusDays(DAYS_AHEAD)));
        });
    }

    /** One request with its history, for the person themself and for whoever may see their attendance. */
    public Detail detail(UUID id) {
        return transaction.execute(tx -> {
            var row = extras.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            var self = people.isMe(row.getEmployeeId());
            if (!self) {
                var visible = punches.visible(null, null, null);
                if (visible.isPresent() && !visible.get().contains(row.getEmployeeId())) {
                    throw new ResponseStatusException(HttpStatus.NOT_FOUND);
                }
            }
            var view = views(List.of(row)).getFirst();
            var lines = history.findByExtraWorkIdOrderByCreatedAtAscIdAsc(id);
            var names = users.byId(Stream.concat(lines.stream().map(ExtraWorkEvent::getCreatedBy), Stream.of(row).map(ExtraShift::getAskedBy))
                    .filter(Objects::nonNull).distinct().toList());
            var zone = zone(row);
            var now = LocalDateTime.ofInstant(clock.instant(), zone);
            var mayAsk = mayAsk(row.getEmployeeId());
            var waits = !row.isRemoved() && row.getAnswer() == ExtraShift.Answer.WAITING;
            var standing = waits || !row.isRemoved() && row.getAnswer() == ExtraShift.Answer.ACCEPTED;
            var open = now.isBefore(view.startsAt());
            var answers = self || mayAsk && people.userIdOf(row.getEmployeeId()).isEmpty();
            return new Detail(view, name(names, row.getAskedBy()),
                    punchRows.findByEmployeeIdAndBusinessDateBetweenOrderByPunchedAtAscIdAsc(row.getEmployeeId(), row.getWorkDate(), row.getWorkDate())
                            .stream().filter(p -> !p.isCancelled()).map(p -> new PunchTime(p.getKind(), p.getPunchedAt())).toList(),
                    zone.getId(),
                    lines.stream().map(l -> new Event(l.getAction(), l.getCreatedAt(), name(names, l.getCreatedBy()), l.getDetails(), l.getNote())).toList(),
                    row.getApprovalRequestId(), mayAsk && standing && open, mayAsk && (waits || standing && open),
                    answers && waits && now.isBefore(view.endsAt()),
                    view.forHr() && !self && people.reaches(Permission.ATTENDANCE_MANAGE, row.getEmployeeId()));
        });
    }

    private static String name(Map<UUID, UserDirectory.Person> names, UUID id) {
        return id == null || !names.containsKey(id) ? null : names.get(id).fullName();
    }

    /** The person's manager, or HR with the right to give shifts who reaches them; nobody for themself. */
    boolean mayAsk(UUID employeeId) {
        return !people.isMe(employeeId) && (people.myDirectReports().contains(employeeId)
                || TenantContext.current().permissions().contains(Permission.ATTENDANCE_ASSIGN)
                        && people.reaches(Permission.ATTENDANCE_ASSIGN, employeeId));
    }

    /** The clock of the branch the person works at on the working day. */
    java.time.ZoneId zone(ExtraShift row) {
        var branch = people.branchByDay(row.getEmployeeId(), row.getWorkDate(), row.getWorkDate()).get(row.getWorkDate());
        return branch == null ? java.time.ZoneOffset.UTC
                : organization.timeZoneOf(branch).map(java.time.ZoneId::of).orElse(java.time.ZoneOffset.UTC);
    }

    /** The agreed extra work of these days, by person and day ("id date"), earliest first. For the attendance lists; no permission check. */
    Map<String, List<View>> byDay(List<AttendanceDay> days) {
        if (days.isEmpty()) {
            return Map.of();
        }
        var from = days.stream().map(AttendanceDay::getWorkDate).min(Comparator.naturalOrder()).orElseThrow();
        var to = days.stream().map(AttendanceDay::getWorkDate).max(Comparator.naturalOrder()).orElseThrow();
        var ids = days.stream().map(AttendanceDay::getEmployeeId).distinct().toList();
        var out = new HashMap<String, List<View>>();
        views(extras.agreed(ids, from, to)).reversed()
                .forEach(v -> out.computeIfAbsent(v.employeeId() + " " + v.date(), k -> new ArrayList<>()).add(v));
        return out;
    }

    private List<Choice> choices() {
        return shifts.findAllByOrderByNameAscIdAsc().stream().filter(s -> s.isActive() && !s.isFlexible())
                .map(s -> new Choice(s.getId(), s.getName(), s.getStartTime(), s.getEndTime())).toList();
    }

    private List<View> views(List<ExtraShift> rows) {
        if (rows.isEmpty()) {
            return List.of();
        }
        var labels = people.labels(rows.stream().map(ExtraShift::getEmployeeId).distinct().toList());
        var byId = new HashMap<UUID, Shift>();
        shifts.findAll().forEach(s -> byId.put(s.getId(), s));
        return rows.stream().map(e -> {
            var label = labels.get(e.getEmployeeId());
            var shift = e.getShiftId() == null ? null : byId.get(e.getShiftId());
            return new View(e.getId(), e.getVersion(), e.getKind(), status(e), e.getEmployeeId(), label == null ? "" : label.number(),
                    label == null ? "" : label.name(), e.getWorkDate(), startsAt(e, shift), endsAt(e, shift), e.getShiftId(),
                    shift == null ? null : shift.getName(), e.getNote(), e.getBenefit(), e.getAnswerNote(), e.getState(), e.getCountsAs(),
                    e.getPart(), e.getWorkedMinutes(), e.getCountedMinutes(), e.getOvertimeMinutes(), e.getOverLimitMinutes(),
                    e.getApprovalStatus(), forHr(e));
        }).sorted(Comparator.comparing(View::startsAt).reversed().thenComparing(View::employeeName, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(View::id)).toList();
    }

    /** Extra shifts of before 2.6c kept no hours of their own: they have those of their shift. */
    static LocalDateTime startsAt(ExtraShift e, Shift shift) {
        return e.getStartsAt() != null ? e.getStartsAt()
                : e.getWorkDate().atTime(shift == null || shift.getStartTime() == null ? LocalTime.MIDNIGHT : shift.getStartTime());
    }

    static LocalDateTime endsAt(ExtraShift e, Shift shift) {
        if (e.getEndsAt() != null) {
            return e.getEndsAt();
        }
        return shift == null || shift.getEndTime() == null ? e.getWorkDate().plusDays(1).atStartOfDay()
                : (shift.crossesMidnight() ? e.getWorkDate().plusDays(1) : e.getWorkDate()).atTime(shift.getEndTime());
    }

    static boolean forHr(ExtraShift e) {
        return !e.isRemoved() && e.getApprovalStatus() == AttendanceDay.OvertimeStatus.PENDING && e.getApprovalRequestId() == null;
    }

    static Status status(ExtraShift e) {
        if (e.isRemoved()) {
            return Status.CANCELLED;
        }
        return switch (e.getAnswer()) {
            case WAITING -> Status.WAITING;
            case DECLINED -> Status.DECLINED;
            case NO_ANSWER -> Status.NO_ANSWER;
            case ACCEPTED -> switch (e.getState()) {
                case PLANNED -> Status.ACCEPTED;
                case IN_PROGRESS -> Status.IN_PROGRESS;
                case NOT_WORKED -> Status.NOT_WORKED;
                case MISSING_PUNCH -> Status.MISSING_PUNCH;
                case DAY_CHANGED -> Status.DAY_CHANGED;
                case WORKED -> switch (e.getApprovalStatus()) {
                    case NONE -> Status.WORKED;
                    case PENDING -> Status.TO_CONFIRM;
                    case APPROVED -> Status.CONFIRMED;
                    case REJECTED -> Status.REJECTED;
                };
            };
        };
    }
}
