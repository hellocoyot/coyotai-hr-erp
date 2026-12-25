package ai.coyot.hr.attendance.application;

import ai.coyot.hr.attendance.domain.Punch;
import ai.coyot.hr.attendance.infrastructure.PunchRepository;
import ai.coyot.hr.employee.application.PeopleLookup;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.criteria.Predicate;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Punching in and out. Everyone with an employee record punches for themself (the server's clock is used, never the
 * phone's) and sees their own punches; managers see their direct reports' punches; HR with {@code attendance.view}
 * sees the people their role reaches and, with {@code attendance.manage}, adds a punch for someone (with a reason) or
 * cancels one (with a reason). A punch is never edited or deleted. This step only records punches: late, absent and
 * half day are decided by the daily calculation (step 2.3).
 */
@Service
public class PunchService {

    /** The longest stretch the HR list or the export shows at once. */
    static final int MOST_DAYS = 31;
    static final int MOST_PEOPLE = 5000;
    static final int MOST_PER_PAGE = 200;
    static final int REASON_MIN = 3;
    static final int REASON_MAX = 500;
    private static final Pattern MOBILE = Pattern.compile("(?i)mobi|android|iphone|ipad|ipod");

    /** Where the phone says it is. All three are empty when it said nothing. */
    public record Place(Double latitude, Double longitude, Double accuracyMetres) {
    }

    /** What the server knows about the device: the browser's own label and the internet address. */
    public record Device(String userAgent, String address) {

        boolean computer() {
            return userAgent == null || !MOBILE.matcher(userAgent).find();
        }
    }

    @Schema(name = "PunchView")
    public record View(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID employeeId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String employeeNumber,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String employeeName,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Punch.Kind kind,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant punchedAt,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate businessDate,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Punch.Source source,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String branchName,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String timeZone,
            Integer distanceMetres,
            BigDecimal accuracyMetres,
            String reason,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean cancelled,
            Instant cancelledAt,
            String cancelReason) {
    }

    @Schema(name = "PunchPage")
    public record Page(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<View> items,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long total,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean canManage) {
    }

    /** What the Punch page needs: where I work, what is asked of me, and today's punches. */
    @Schema(name = "MyPunchDay")
    public record MyDay(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant now,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate date,
            String timeZone,
            String branchName,
            /** Why punching is not possible now (a code the screen translates); empty when it is. */
            String blocked,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean gpsRequired,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int radiusMetres,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<View> punches) {
    }

    /** The saved punch, and a warning code when it repeats the one before ("You already punched in at 09:02"). */
    @Schema(name = "PunchResult")
    public record Result(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) View punch,
            String warning,
            Instant warningAt) {
    }

    private final PunchRepository punches;
    private final PunchRuleService rules;
    private final PeopleLookup people;
    private final OrganizationLookup organization;
    private final WorkCalendar calendar;
    private final DailyAttendance daily;
    private final AttendanceLocks locks;
    private final TransactionTemplate transaction;
    private final Clock clock;

    PunchService(PunchRepository punches, PunchRuleService rules, PeopleLookup people, OrganizationLookup organization,
            WorkCalendar calendar, DailyAttendance daily, AttendanceLocks locks, TransactionTemplate transaction,
            Clock clock) {
        this.punches = punches;
        this.rules = rules;
        this.people = people;
        this.organization = organization;
        this.calendar = calendar;
        this.daily = daily;
        this.locks = locks;
        this.transaction = transaction;
        this.clock = clock;
    }

    // ----- Me → Punch -----

    /** Where I work today, what is asked of me, and my punches today. */
    public MyDay today(Device device) {
        var me = me();
        var now = clock.instant();
        return transaction.execute(tx -> {
            var found = whereIWork(me, now);
            if (found.blocked() != null) {
                return new MyDay(now, LocalDate.now(clock), null, null, found.blocked(), false, 0, List.of());
            }
            var zone = found.zone();
            var local = now.atZone(zone);
            var rule = rules.ruleOf(found.place().id());
            var gps = rule.gpsRequired() && !rules.isExempt(me);
            var blocked = deviceBlock(rule, device);
            var businessDate = businessDate(me, local.toLocalDateTime());
            var mine = punches.findByEmployeeIdAndBusinessDateBetweenOrderByPunchedAtAscIdAsc(me, businessDate, businessDate);
            return new MyDay(now, local.toLocalDate(), zone.getId(), found.place().name(), blocked, gps,
                    found.place().radiusMetres(), views(mine));
        });
    }

    /** Punch in or out for myself. */
    public Result punch(Punch.Kind kind, Place place, Device device) {
        var scope = TenantContext.current();
        var me = me();
        if (kind == null) {
            throw new AttendanceException("punch.kind");
        }
        var now = clock.instant();
        return transaction.execute(tx -> {
            var found = whereIWork(me, now);
            if (found.blocked() != null) {
                throw new AttendanceException(found.blocked());
            }
            var branch = found.place();
            var rule = rules.ruleOf(branch.id());
            var blocked = deviceBlock(rule, device);
            if (blocked != null) {
                throw new AttendanceException(blocked);
            }
            var distance = checkPlace(rule.gpsRequired() && !rules.isExempt(me), branch, place);
            var local = now.atZone(found.zone());
            var businessDate = businessDate(me, local.toLocalDateTime());
            var earlier = punches.findByEmployeeIdAndBusinessDateBetweenOrderByPunchedAtAscIdAsc(me, businessDate, businessDate)
                    .stream().filter(p -> !p.isCancelled()).reduce((a, b) -> b);
            var punch = new Punch(me, branch.id(), kind, now, businessDate,
                    device.computer() ? Punch.Source.COMPUTER : Punch.Source.PHONE);
            if (place != null && place.latitude() != null && place.longitude() != null) {
                punch.setPlace(decimal(place.latitude(), 6), decimal(place.longitude(), 6),
                        place.accuracyMetres() == null ? null : decimal(Math.max(0, place.accuracyMetres()), 1),
                        distance);
            }
            punch.touch(scope.userId(), now);
            var saved = punches.saveAndFlush(punch);
            daily.recalculate(me, businessDate, businessDate);
            var repeat = earlier.filter(p -> p.getKind() == kind);
            return new Result(views(List.of(saved)).getFirst(),
                    repeat.map(p -> kind == Punch.Kind.IN ? "punch.already-in" : "punch.already-out").orElse(null),
                    repeat.map(Punch::getPunchedAt).orElse(null));
        });
    }

    /** My own punches over a stretch of business days (at most 31 days). */
    public List<View> mine(LocalDate from, LocalDate to) {
        var me = me();
        checkRange(from, to);
        return transaction.execute(tx -> views(
                punches.findByEmployeeIdAndBusinessDateBetweenOrderByPunchedAtAscIdAsc(me, from, to).reversed()));
    }

    // ----- People → Attendance → Punches -----

    /**
     * The punches of a stretch of days (at most 31) for the people the signed-in person may see: a role with
     * {@code attendance.view} sees the people it reaches, a manager sees their direct reports. Newest first.
     */
    public Page list(LocalDate from, LocalDate to, UUID branch, UUID department, UUID employee, int page, int size) {
        checkRange(from, to);
        if (page < 0 || size < 1 || size > MOST_PER_PAGE) {
            throw new AttendanceException("punch.page");
        }
        var visible = visible(branch, department, employee);
        var canManage = TenantContext.current().permissions().contains(Permission.ATTENDANCE_MANAGE);
        return transaction.execute(tx -> {
            var found = punches.findAll(matching(from, to, visible), PageRequest.of(page, size,
                    Sort.by(Sort.Order.desc("punchedAt"), Sort.Order.desc("id"))));
            return new Page(views(found.getContent()), found.getTotalElements(), canManage);
        });
    }

    /** Every punch of the list's filters, for the Excel file. Needs {@code attendance.view}. */
    List<View> forExport(LocalDate from, LocalDate to, UUID branch, UUID department, UUID employee, int most) {
        TenantContext.require(Permission.ATTENDANCE_VIEW);
        checkRange(from, to);
        var visible = visible(branch, department, employee);
        return transaction.execute(tx -> views(punches.findAll(matching(from, to, visible),
                PageRequest.of(0, most, Sort.by(Sort.Order.asc("businessDate"), Sort.Order.asc("punchedAt"),
                        Sort.Order.asc("id")))).getContent()));
    }

    private static Specification<Punch> matching(LocalDate from, LocalDate to, Optional<Set<UUID>> visible) {
        return (root, query, cb) -> {
            var all = new ArrayList<Predicate>();
            all.add(cb.between(root.get("businessDate"), from, to));
            visible.ifPresent(ids -> all.add(ids.isEmpty() ? cb.disjunction() : root.get("employeeId").in(ids)));
            return cb.and(all.toArray(Predicate[]::new));
        };
    }

    /** The people whose punches the signed-in person may see; empty means everyone in the company. */
    Optional<Set<UUID>> visible(UUID branch, UUID department, UUID employee) {
        var scope = TenantContext.current();
        if (scope.tenantId() == null) {
            throw new AccessDeniedException("No active company");
        }
        var holds = scope.permissions().contains(Permission.ATTENDANCE_VIEW);
        var reports = people.myDirectReports();
        if (!holds && reports.isEmpty()) {
            throw new AccessDeniedException("Missing permission " + Permission.ATTENDANCE_VIEW.code());
        }
        Set<UUID> ids = new HashSet<>();
        var everyone = false;
        if (holds) {
            if (scope.limit(Permission.ATTENDANCE_VIEW).isEmpty() && branch == null && department == null) {
                everyone = true;
            } else {
                people.reachable(Permission.ATTENDANCE_VIEW, department, branch, MOST_PEOPLE)
                        .forEach(p -> ids.add(p.id()));
            }
        }
        if (!everyone && branch == null && department == null) {
            ids.addAll(reports);
        }
        if (employee != null) {
            if (everyone) {
                return Optional.of(Set.of(employee));
            }
            ids.retainAll(Set.of(employee));
            return Optional.of(ids);
        }
        return everyone ? Optional.empty() : Optional.of(ids);
    }

    // ----- HR adds or cancels a punch -----

    /** HR adds a punch for someone: a date, a clock time on the branch's clock, and a reason. */
    public UUID add(UUID employeeId, Punch.Kind kind, LocalDate date, LocalTime time, String reason) {
        var scope = TenantContext.require(Permission.ATTENDANCE_MANAGE);
        var why = reason == null ? "" : reason.strip();
        if (kind == null || date == null || time == null) {
            throw new AttendanceException("punch.fields");
        }
        if (why.length() < REASON_MIN || why.length() > REASON_MAX) {
            throw new AttendanceException("punch.reason");
        }
        people.requireReachForChange(Permission.ATTENDANCE_MANAGE, employeeId);
        var now = clock.instant();
        return transaction.execute(tx -> {
            var branchId = people.branchByDay(employeeId, date, date).get(date);
            if (branchId == null) {
                throw new AttendanceException("punch.no-branch");
            }
            var branch = organization.place(branchId).orElseThrow(() -> new AttendanceException("punch.no-branch"));
            var zone = zone(branch.timeZone());
            var at = date.atTime(time).atZone(zone);
            if (at.toInstant().isAfter(now)) {
                throw new AttendanceException("punch.future");
            }
            var punch = new Punch(employeeId, branchId, kind, at.toInstant(),
                    businessDate(employeeId, at.toLocalDateTime()), Punch.Source.HR);
            punch.setReason(why);
            punch.touch(scope.userId(), now);
            locks.requireOpen(employeeId, punch.getBusinessDate());
            var id = punches.saveAndFlush(punch).getId();
            daily.recalculate(employeeId, punch.getBusinessDate(), punch.getBusinessDate());
            return id;
        });
    }

    /** HR cancels a punch with a reason. The punch stays in the list, struck out. */
    public void cancel(UUID id, String reason) {
        var scope = TenantContext.require(Permission.ATTENDANCE_MANAGE);
        var why = reason == null ? "" : reason.strip();
        if (why.length() < REASON_MIN || why.length() > REASON_MAX) {
            throw new AttendanceException("punch.reason");
        }
        var now = clock.instant();
        transaction.executeWithoutResult(tx -> {
            var punch = punches.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            people.requireReachForChange(Permission.ATTENDANCE_MANAGE, punch.getEmployeeId());
            if (punch.isCancelled()) {
                throw new AttendanceException("punch.already-cancelled");
            }
            locks.requireOpen(punch.getEmployeeId(), punch.getBusinessDate());
            punch.cancel(scope.userId(), now, why);
            punch.touch(scope.userId(), now);
            punches.flush();
            daily.recalculate(punch.getEmployeeId(), punch.getBusinessDate(), punch.getBusinessDate());
        });
    }

    // ----- the rules behind a punch -----

    private record Found(String blocked, OrganizationLookup.BranchPlace place, ZoneId zone) {
    }

    /** The branch and clock of the person's job now, or the reason they cannot punch. */
    private Found whereIWork(UUID me, Instant now) {
        // The job depends on the date, and the date on the job's branch: take the job whose own clock is on its day.
        var utc = now.atZone(java.time.ZoneOffset.UTC).toLocalDate();
        for (var date = utc.plusDays(1); !date.isBefore(utc.minusDays(1)); date = date.minusDays(1)) {
            var job = people.placementOn(me, date).orElse(null);
            var place = job == null || job.branchId() == null ? null : organization.place(job.branchId()).orElse(null);
            if (place == null || !now.atZone(zone(place.timeZone())).toLocalDate().equals(date)) {
                continue;
            }
            if (!job.exited()) {
                return new Found(null, place, zone(place.timeZone()));
            }
            return lastNight(me, now, date).orElseGet(() -> new Found("punch.not-active", null, null));
        }
        return new Found("punch.no-branch", null, null);
    }

    /** Someone who left today may still end the night shift of their last day. */
    private Optional<Found> lastNight(UUID me, Instant now, LocalDate left) {
        var before = people.placementOn(me, left.minusDays(1)).filter(p -> !p.exited() && p.branchId() != null)
                .flatMap(p -> organization.place(p.branchId()));
        return before.filter(place -> businessDate(me, now.atZone(zone(place.timeZone())).toLocalDateTime()).isBefore(left))
                .map(place -> new Found(null, place, zone(place.timeZone())));
    }

    private static ZoneId zone(String name) {
        try {
            return ZoneId.of(name);
        } catch (DateTimeException | NullPointerException e) {
            throw new AttendanceException("punch.no-time-zone");
        }
    }

    /** A computer may punch only where the branch allows it, from the office network when one is listed. */
    private static String deviceBlock(PunchRuleService.Rule rule, Device device) {
        if (!device.computer()) {
            return null;
        }
        if (!rule.computerAllowed()) {
            return "punch.computer-not-allowed";
        }
        return PunchNetworks.allows(rule.officeNetworks(), device.address()) ? null : "punch.network";
    }

    /**
     * The GPS check. When GPS is needed the phone must say where it is, and the place must be inside the branch radius
     * (exactly on the edge counts as inside). When it is not needed, a place that was sent is still measured and kept.
     * Returns the distance in whole metres, or {@code null} when there was nothing to measure.
     */
    static Integer checkPlace(boolean required, OrganizationLookup.BranchPlace branch, Place place) {
        var said = place != null && place.latitude() != null && place.longitude() != null;
        if (said && (place.latitude() < -90 || place.latitude() > 90 || place.longitude() < -180
                || place.longitude() > 180 || Double.isNaN(place.latitude()) || Double.isNaN(place.longitude()))) {
            throw new AttendanceException("punch.location-invalid");
        }
        if (required && !said) {
            throw new AttendanceException("punch.location-needed");
        }
        if (!said || !branch.hasPoint()) {
            if (required) {
                throw new AttendanceException("punch.branch-no-place");
            }
            return null;
        }
        var metres = PunchGeometry.metres(place.latitude(), place.longitude(), branch.latitude().doubleValue(),
                branch.longitude().doubleValue());
        if (required && !PunchGeometry.inside(metres, branch.radiusMetres())) {
            throw new AttendanceException("punch.outside-area");
        }
        return (int) Math.round(metres);
    }

    /** The business day of a punch at this clock time, with the night-shift rule. */
    LocalDate businessDate(UUID employeeId, java.time.LocalDateTime local) {
        return businessDate(employeeId, local, List.of(), List.of());
    }

    /**
     * The same, for a request that also changes other punches of the day.
     *
     * @param addedIns punch-ins the request adds
     * @param removed punches the request takes away
     */
    LocalDate businessDate(UUID employeeId, java.time.LocalDateTime local, List<java.time.LocalDateTime> addedIns,
            List<UUID> removed) {
        var date = local.toLocalDate();
        var days = calendar.days(employeeId, date.minusDays(1), date);
        var before = days.get(0);
        var onDay = days.get(1);
        var night = PunchDays.nightShift(before);
        if (night != null && before.kind() == WorkCalendar.Kind.WEEKLY_OFF
                && !workedTheNight(employeeId, before.date(), night, addedIns, removed)) {
            night = null;
        }
        return PunchDays.businessDate(local, night, onDay.shift());
    }

    /** On a weekly off: whether the person punched in for that night. */
    private boolean workedTheNight(UUID employeeId, LocalDate date, WorkCalendar.ShiftRules night,
            List<java.time.LocalDateTime> addedIns, List<UUID> removed) {
        return addedIns.stream().anyMatch(in -> PunchDays.cameInForTheNight(date, night, in))
                || punches.findByEmployeeIdAndBusinessDateBetweenOrderByPunchedAtAscIdAsc(employeeId, date, date).stream()
                        .filter(p -> p.getKind() == Punch.Kind.IN && !p.isCancelled() && !removed.contains(p.getId()))
                        .anyMatch(p -> PunchDays.cameInForTheNight(date, night, p.getPunchedAt()
                                .atZone(zone(organization.timeZoneOf(p.getLocationId()).orElse(null))).toLocalDateTime()));
    }

    private UUID me() {
        var scope = TenantContext.current();
        if (scope.tenantId() == null) {
            throw new AccessDeniedException("No active company");
        }
        return people.myEmployeeId().orElseThrow(() -> new AccessDeniedException("No employee record"));
    }

    private static void checkRange(LocalDate from, LocalDate to) {
        if (from == null || to == null || to.isBefore(from) || from.plusDays(MOST_DAYS - 1L).isBefore(to)) {
            throw new AttendanceException("punch.range");
        }
    }

    private static BigDecimal decimal(double value, int scale) {
        return BigDecimal.valueOf(value).setScale(scale, RoundingMode.HALF_UP);
    }

    private List<View> views(List<Punch> rows) {
        if (rows.isEmpty()) {
            return List.of();
        }
        var labels = people.labels(rows.stream().map(Punch::getEmployeeId).distinct().toList());
        var places = new HashMap<UUID, OrganizationLookup.BranchPlace>();
        organization.places().forEach(p -> places.put(p.id(), p));
        var out = new ArrayList<View>();
        for (var p : rows) {
            var label = labels.get(p.getEmployeeId());
            var place = places.get(p.getLocationId());
            out.add(new View(p.getId(), p.getEmployeeId(), label == null ? "" : label.number(),
                    label == null ? "" : label.name(), p.getKind(), p.getPunchedAt(), p.getBusinessDate(),
                    p.getSource(), place == null ? "" : place.name(), place == null ? "UTC" : place.timeZone(),
                    p.getDistanceM(), p.getAccuracyM(), p.getReason(), p.isCancelled(), p.getCancelledAt(),
                    p.getCancelReason()));
        }
        return out;
    }
}
