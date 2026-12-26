package ai.coyot.hr.leave.application;

import ai.coyot.hr.leave.domain.LeaveCancellation;
import ai.coyot.hr.leave.domain.LeaveRequest;
import ai.coyot.hr.leave.infrastructure.LeaveCancellationRepository;
import ai.coyot.hr.leave.infrastructure.LeaveRequestRepository;
import ai.coyot.hr.leave.infrastructure.LeaveTypeRepository;
import ai.coyot.hr.workflow.ApprovalKinds;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Lets a company choose different approval steps for each kind of leave, also for cancelling it. */
@Component
@Transactional(readOnly = true)
class LeaveApprovalKinds implements ApprovalKinds {

    private final LeaveTypeRepository types;
    private final LeaveRequestRepository requests;
    private final LeaveCancellationRepository cancellations;

    LeaveApprovalKinds(LeaveTypeRepository types, LeaveRequestRepository requests,
            LeaveCancellationRepository cancellations) {
        this.types = types;
        this.requests = requests;
        this.cancellations = cancellations;
    }

    @Override
    public List<String> types() {
        return List.of(LeaveTexts.REQUEST, LeaveTexts.CANCELLATION);
    }

    @Override
    public List<Kind> all() {
        return types.findAllByOrderBySortOrderAscNameAscIdAsc().stream()
                .map(t -> new Kind(t.getId().toString(), t.getName(), t.isActive())).toList();
    }

    @Override
    public Optional<String> kindOf(String type, String subjectRef) {
        var id = UUID.fromString(subjectRef);
        var request = LeaveTexts.CANCELLATION.equals(type)
                ? cancellations.findById(id).map(LeaveCancellation::getRequestId).flatMap(requests::findById)
                : requests.findById(id);
        return request.map(LeaveRequest::getLeaveTypeId).map(UUID::toString);
    }
}
