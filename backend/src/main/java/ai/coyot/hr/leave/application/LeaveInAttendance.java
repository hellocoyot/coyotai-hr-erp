package ai.coyot.hr.leave.application;

import ai.coyot.hr.attendance.application.LeaveOnDays;
import ai.coyot.hr.leave.domain.LeaveCancellation;
import ai.coyot.hr.leave.domain.LeavePart;
import ai.coyot.hr.leave.domain.LeaveRequest;
import ai.coyot.hr.leave.domain.LeaveRequestDay;
import ai.coyot.hr.leave.domain.LeaveType;
import ai.coyot.hr.leave.infrastructure.LeaveCancellationRepository;
import ai.coyot.hr.leave.infrastructure.LeaveRequestDayRepository;
import ai.coyot.hr.leave.infrastructure.LeaveRequestRepository;
import ai.coyot.hr.leave.infrastructure.LeaveTypeRepository;
import ai.coyot.hr.tenancy.application.ModuleLookup;
import ai.coyot.hr.tenancy.application.TenantContext;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Tells attendance which days are leave, and which days still wait for a decision before a month can be locked. */
@Component
@Transactional(readOnly = true)
class LeaveInAttendance implements LeaveOnDays {

    private final LeaveRequestRepository requests;
    private final LeaveRequestDayRepository days;
    private final LeaveCancellationRepository cancellations;
    private final LeaveTypeRepository types;
    private final ModuleLookup modules;
    private final LeavePeople people;

    LeaveInAttendance(LeaveRequestRepository requests, LeaveRequestDayRepository days,
            LeaveCancellationRepository cancellations, LeaveTypeRepository types, ModuleLookup modules, LeavePeople people) {
        this.requests = requests;
        this.days = days;
        this.cancellations = cancellations;
        this.types = types;
        this.modules = modules;
        this.people = people;
    }

    @Override
    public Map<LocalDate, DayLeave> approved(UUID employeeId, LocalDate from, LocalDate to) {
        var found = days.findByEmployeeIdAndLeaveDateBetweenAndCancelledFalseOrderByLeaveDateAsc(employeeId, from, to).stream()
                .filter(d -> d.getDays().signum() > 0).toList();
        if (found.isEmpty()) {
            return Map.of();
        }
        var typeOf = requests.findAllById(found.stream().map(LeaveRequestDay::getRequestId).distinct().toList()).stream()
                .filter(r -> r.getStatus() == LeaveRequest.Status.APPROVED)
                .collect(Collectors.toMap(LeaveRequest::getId, LeaveRequest::getLeaveTypeId));
        var paid = types.findAllById(typeOf.values().stream().distinct().toList()).stream()
                .collect(Collectors.toMap(LeaveType::getId, LeaveType::isPaid));
        return found.stream().filter(d -> typeOf.containsKey(d.getRequestId()))
                .collect(Collectors.groupingBy(LeaveRequestDay::getLeaveDate)).entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, e -> {
                    var rows = e.getValue();
                    return new DayLeave(rows.stream().anyMatch(d -> d.getPart() != LeavePart.SECOND),
                            rows.stream().anyMatch(d -> d.getPart() != LeavePart.FIRST),
                            sum(rows.stream().filter(d -> paid.get(typeOf.get(d.getRequestId()))).toList()),
                            sum(rows.stream().filter(d -> !paid.get(typeOf.get(d.getRequestId()))).toList()));
                }));
    }

    @Override
    public List<Waiting> undecided(LocalDate from, LocalDate to) {
        return moduleOff() ? List.of() : asked(taking(from, to));
    }

    @Override
    public List<Waiting> waiting(LocalDate from, LocalDate to) {
        // With the module switched off nobody can see or finish these requests, so they hold nothing up.
        if (moduleOff()) {
            return List.of();
        }
        var found = taking(from, to);
        var out = new ArrayList<>(asked(found));
        for (var wish : cancellations.findByStatus(LeaveCancellation.Status.OPEN)) {
            found.stream().filter(d -> d.getRequestId().equals(wish.getRequestId())
                            && !d.getLeaveDate().isBefore(wish.getFromDate()) && !d.getLeaveDate().isAfter(wish.getToDate()))
                    .forEach(d -> out.add(new Waiting(d.getEmployeeId(), d.getLeaveDate())));
        }
        return out;
    }

    @Override
    public boolean givesCompOff(UUID employeeId, LocalDate day) {
        return modules.enabledFor(TenantContext.current().tenantId()).contains("leave")
                && people.open(employeeId).filter(p -> p.types().stream()
                        .anyMatch(t -> t.getKind() == LeaveType.Kind.COMP_OFF && t.isActive() && p.ruleOn(t, day).isPresent())).isPresent();
    }

    private boolean moduleOff() {
        return !modules.enabledFor(TenantContext.current().tenantId()).contains("leave");
    }

    /** The days that leave takes, or would take. */
    private List<LeaveRequestDay> taking(LocalDate from, LocalDate to) {
        return days.findByLeaveDateBetweenAndCancelledFalse(from, to).stream().filter(d -> d.getDays().signum() > 0).toList();
    }

    private List<Waiting> asked(List<LeaveRequestDay> found) {
        var open = requests.findByStatus(LeaveRequest.Status.OPEN).stream().map(LeaveRequest::getId).collect(Collectors.toSet());
        return found.stream().filter(d -> open.contains(d.getRequestId())).map(d -> new Waiting(d.getEmployeeId(), d.getLeaveDate())).toList();
    }

    private static BigDecimal sum(List<LeaveRequestDay> rows) {
        return rows.stream().map(LeaveRequestDay::getDays).reduce(new BigDecimal("0.0"), BigDecimal::add);
    }
}
