package ai.coyot.hr.leave.application;

import ai.coyot.hr.employee.application.DashboardPeople;
import ai.coyot.hr.employee.application.DashboardPeople.Who;
import ai.coyot.hr.leave.domain.LeavePart;
import ai.coyot.hr.leave.domain.LeaveRequest;
import ai.coyot.hr.leave.domain.LeaveRequestDay;
import ai.coyot.hr.leave.domain.LeaveType;
import ai.coyot.hr.leave.infrastructure.LeaveRequestDayRepository;
import ai.coyot.hr.leave.infrastructure.LeaveRequestRepository;
import ai.coyot.hr.leave.infrastructure.LeaveTypeRepository;
import ai.coyot.hr.tenancy.application.Permission;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * "On leave today" on the HR dashboard (step 2.8): approved leave that takes a day or half a day, paid or unpaid. Leave
 * that still waits and optional holidays are not leave here (owner's decisions, 2026-12-30).
 */
@Service
public class LeaveDashboard {

    /** The most names the list carries; the count is always complete. */
    static final int MOST_ITEMS = 500;

    @Schema(name = "LeaveDashboardPart")
    public record Part(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String leaveType,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LeavePart part) {
    }

    @Schema(name = "LeaveDashboardPerson")
    public record Item(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID employeeId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String employeeNumber,
            /** One, or two when each half of the day is another kind of leave. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Part> leave) {
    }

    @Schema(name = "LeaveDashboard")
    public record Dashboard(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long count,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Item> items) {
    }

    private final DashboardPeople people;
    private final LeaveRequestRepository requests;
    private final LeaveRequestDayRepository days;
    private final LeaveTypeRepository types;

    LeaveDashboard(DashboardPeople people, LeaveRequestRepository requests, LeaveRequestDayRepository days, LeaveTypeRepository types) {
        this.people = people;
        this.requests = requests;
        this.days = days;
        this.types = types;
    }

    /** By name, optionally for one legal company and/or one branch. */
    @Transactional(readOnly = true)
    public Dashboard onLeaveToday(UUID legalEntityId, UUID branchId) {
        var working = people.visible(Permission.LEAVE_VIEW, legalEntityId, branchId).stream().filter(Who::employed).toList();
        if (working.isEmpty()) {
            return new Dashboard(0, List.of());
        }
        var todays = working.stream().map(Who::today).collect(Collectors.toCollection(TreeSet::new));
        var found = days.findByLeaveDateBetweenAndCancelledFalse(todays.first(), todays.last()).stream()
                .filter(d -> d.getDays().signum() > 0).toList(); // leave over a weekly off or holiday takes nothing
        var approved = requests.findAllById(found.stream().map(LeaveRequestDay::getRequestId).distinct().toList()).stream()
                .filter(r -> r.getStatus() == LeaveRequest.Status.APPROVED)
                .collect(Collectors.toMap(LeaveRequest::getId, LeaveRequest::getLeaveTypeId));
        var names = types.findAll().stream().collect(Collectors.toMap(LeaveType::getId, LeaveType::getName));
        var byPerson = new HashMap<UUID, List<LeaveRequestDay>>();
        found.stream().filter(d -> approved.containsKey(d.getRequestId()))
                .forEach(d -> byPerson.computeIfAbsent(d.getEmployeeId(), k -> new ArrayList<>()).add(d));
        var items = working.stream().map(who -> new Item(who.id(), who.name(), who.number(),
                        byPerson.getOrDefault(who.id(), List.of()).stream().filter(d -> d.getLeaveDate().equals(who.today()))
                                .sorted(Comparator.comparing(LeaveRequestDay::getPart))
                                .map(d -> new Part(names.get(approved.get(d.getRequestId())), d.getPart())).toList()))
                .filter(i -> !i.leave().isEmpty()).toList();
        return new Dashboard(items.size(), items.size() > MOST_ITEMS ? items.subList(0, MOST_ITEMS) : items);
    }
}
