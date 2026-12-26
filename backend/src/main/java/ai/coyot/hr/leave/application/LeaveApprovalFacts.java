package ai.coyot.hr.leave.application;

import ai.coyot.hr.employee.application.PeopleLookup;
import ai.coyot.hr.leave.domain.LeaveRequest;
import ai.coyot.hr.leave.domain.LeaveRequestDay;
import ai.coyot.hr.leave.domain.LeaveType;
import ai.coyot.hr.leave.infrastructure.LeaveRequestDayRepository;
import ai.coyot.hr.leave.infrastructure.LeaveRequestRepository;
import ai.coyot.hr.leave.infrastructure.LeaveTypeRepository;
import ai.coyot.hr.workflow.ApprovalFacts;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * What an approver sees beside a leave request, as it is now: the balance that stays, whether the document was given,
 * and who else in the same team is away. Never what kind of leave the others have.
 */
@Component
class LeaveApprovalFacts implements ApprovalFacts {

    private static final int MOST_NAMES = 10;
    private static final DateTimeFormatter SHORT = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH);

    private final LeaveRequestRepository requests;
    private final LeaveRequestDayRepository days;
    private final LeaveTypeRepository types;
    private final LeaveBalances balances;
    private final CompOffs compOffs;
    private final LeavePeople leavePeople;
    private final PeopleLookup people;

    LeaveApprovalFacts(LeaveRequestRepository requests, LeaveRequestDayRepository days, LeaveTypeRepository types,
            LeaveBalances balances, CompOffs compOffs, LeavePeople leavePeople, PeopleLookup people) {
        this.requests = requests;
        this.days = days;
        this.types = types;
        this.balances = balances;
        this.compOffs = compOffs;
        this.leavePeople = leavePeople;
        this.people = people;
    }

    @Override
    public String type() {
        return LeaveTexts.REQUEST;
    }

    @Override
    public Map<String, String> facts(String subjectRef, boolean own) {
        var out = new LinkedHashMap<String, String>();
        requests.findById(UUID.fromString(subjectRef)).filter(r -> r.getStatus() == LeaveRequest.Status.OPEN).ifPresent(request -> {
            var type = types.findById(request.getLeaveTypeId()).orElseThrow();
            if (type.getKind() == LeaveType.Kind.STANDARD) {
                balance(request, type).ifPresent(text -> out.put("Balance after this leave", text));
            } else if (CompOffs.is(type)) {
                leavePeople.open(request.getEmployeeId()).ifPresent(person -> out.put("Balance after this leave", LeaveTexts.number(
                        compOffs.standing(person, type, null, List.of()).available(person.today())) + " days"));
            }
            if (request.getDocumentFileId() != null) {
                out.put("Document", "Given");
            } else if (request.isDocumentNeeded()) {
                out.put("Document", "Missing");
            }
            if (!own) {
                out.put("Also away", alsoAway(request));
            }
        });
        return out;
    }

    private java.util.Optional<String> balance(LeaveRequest request, LeaveType type) {
        return leavePeople.open(request.getEmployeeId()).map(person -> {
            var last = new TreeMap<LocalDate, LocalDate>();
            days.findByRequestIdOrderByLeaveDateAsc(request.getId()).stream()
                    .filter(d -> !d.isCancelled() && d.getDays().signum() > 0)
                    .forEach(d -> balances.periodOf(person, type, d.getLeaveDate()).ifPresent(y -> last.put(y.start(), d.getLeaveDate())));
            return last.values().stream().map(day -> {
                var year = balances.periodOf(person, type, day).orElseThrow();
                var account = balances.account(person, type, year, null, List.of());
                return LeaveTexts.number(account.left(day)) + " days"
                        + (last.size() > 1 ? " (year from " + LeaveTexts.DATE.format(year.start()) + ")" : "");
            }).collect(Collectors.joining(", "));
        }).filter(text -> !text.isEmpty());
    }

    private String alsoAway(LeaveRequest request) {
        var team = people.teammates(request.getEmployeeId());
        var found = days.findByLeaveDateBetweenAndCancelledFalse(request.getFromDate(), request.getToDate()).stream()
                .filter(d -> d.getDays().signum() > 0 && team.contains(d.getEmployeeId())).toList();
        var approved = requests.findAllById(found.stream().map(LeaveRequestDay::getRequestId).distinct().toList()).stream()
                .filter(r -> r.getStatus() == LeaveRequest.Status.APPROVED).map(LeaveRequest::getId).collect(Collectors.toSet());
        var dates = new LinkedHashMap<UUID, TreeSet<LocalDate>>();
        found.stream().filter(d -> approved.contains(d.getRequestId()))
                .forEach(d -> dates.computeIfAbsent(d.getEmployeeId(), k -> new TreeSet<>()).add(d.getLeaveDate()));
        if (dates.isEmpty()) {
            return "Nobody else in the team";
        }
        var names = people.labels(dates.keySet());
        var text = dates.entrySet().stream().limit(MOST_NAMES).map(e -> names.get(e.getKey()).name() + " ("
                + (e.getValue().size() == 1 ? SHORT.format(e.getValue().first())
                        : SHORT.format(e.getValue().first()) + "–" + SHORT.format(e.getValue().last())) + ")")
                .collect(Collectors.joining(", "));
        return dates.size() > MOST_NAMES ? text + " and " + (dates.size() - MOST_NAMES) + " more" : text;
    }
}
