package ai.coyot.hr.leave.application;

import ai.coyot.hr.leave.domain.LeaveRequest;
import ai.coyot.hr.leave.domain.LeaveType;
import ai.coyot.hr.leave.infrastructure.LeaveRequestDayRepository;
import ai.coyot.hr.leave.infrastructure.LeaveRequestRepository;
import ai.coyot.hr.leave.infrastructure.LeaveTypeRepository;
import ai.coyot.hr.workflow.ApprovalFacts;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * What an approver sees beside a leave request, as it is now: the balance that stays and whether the document
 * was given. Not who else is away (owner's decision, 2026-12-29).
 */
@Component
class LeaveApprovalFacts implements ApprovalFacts {

    private final LeaveRequestRepository requests;
    private final LeaveRequestDayRepository days;
    private final LeaveTypeRepository types;
    private final LeaveBalances balances;
    private final CompOffs compOffs;
    private final LeavePeople leavePeople;

    LeaveApprovalFacts(LeaveRequestRepository requests, LeaveRequestDayRepository days, LeaveTypeRepository types,
            LeaveBalances balances, CompOffs compOffs, LeavePeople leavePeople) {
        this.requests = requests;
        this.days = days;
        this.types = types;
        this.balances = balances;
        this.compOffs = compOffs;
        this.leavePeople = leavePeople;
    }

    @Override
    public String type() {
        return LeaveTexts.REQUEST;
    }

    @Override
    public Map<String, String> facts(String subjectRef) {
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
}
