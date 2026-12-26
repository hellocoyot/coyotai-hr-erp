package ai.coyot.hr.leave.application;

import ai.coyot.hr.leave.domain.LeavePart;
import ai.coyot.hr.leave.domain.LeaveRequest;
import ai.coyot.hr.leave.domain.LeaveType;
import ai.coyot.hr.notification.NotificationType;
import ai.coyot.hr.workflow.ApprovalType;
import ai.coyot.hr.workflow.StepDef;
import ai.coyot.hr.workflow.StepKind;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The words of leave requests in Approvals and in messages, and the kinds of request and message. */
final class LeaveTexts {

    static final String REQUEST = "leave.request";
    static final String CANCELLATION = "leave.cancellation";
    static final String CANCELLED_NOTICE = "leave.cancelled";
    static final String ENTERED_NOTICE = "leave.entered";
    static final String CANCELLED_BY_HR_NOTICE = "leave.entry-cancelled";
    static final String BALANCE_NOTICE = "leave.balance-changed";
    static final String EXPIRING_NOTICE = "leave.comp-off-expiring";
    static final String TAKEN_BACK_NOTICE = "leave.comp-off-taken-back";
    /** A company may make an approval step depend on it, for example a last approval for more than 10 days. */
    static final String DAYS = "Days";

    static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.ENGLISH);

    private LeaveTexts() {
    }

    static String title(LeaveType type, LeaveRequest request) {
        return type.getName() + ": " + dates(request);
    }

    static String cancelTitle(LeaveType type, LocalDate from, LocalDate to) {
        return "Cancel " + type.getName() + ": " + dates(from, LeavePart.FULL, to, LeavePart.FULL);
    }

    static Map<String, String> facts(LeaveType type, LeaveRequest request, BigDecimal days) {
        var out = new LinkedHashMap<String, String>();
        out.put("Leave", type.getName() + (type.isPaid() ? "" : " (unpaid)"));
        out.put("Dates", dates(request));
        out.put(DAYS, number(days));
        return out;
    }

    static Map<String, String> cancelFacts(LeaveType type, LeaveRequest request, LocalDate from, LocalDate to,
            BigDecimal days) {
        var out = new LinkedHashMap<String, String>();
        out.put("Leave", type.getName() + (type.isPaid() ? "" : " (unpaid)"));
        out.put("Approved for", dates(request));
        out.put("Cancel", dates(from, LeavePart.FULL, to, LeavePart.FULL));
        out.put(DAYS, number(days));
        return out;
    }

    static String dates(LeaveRequest request) {
        return dates(request.getFromDate(), request.getFromPart(), request.getToDate(), request.getToPart());
    }

    static String dates(LocalDate from, LeavePart fromPart, LocalDate to, LeavePart toPart) {
        if (from.equals(to)) {
            return DATE.format(from) + half(fromPart);
        }
        return DATE.format(from) + half(fromPart) + " to " + DATE.format(to) + half(toPart);
    }

    private static String half(LeavePart part) {
        return switch (part) {
            case FULL -> "";
            case FIRST -> " (first half)";
            case SECOND -> " (second half)";
        };
    }

    /** 2 rather than 2.0, and 2.5. */
    static String number(BigDecimal days) {
        return days.signum() == 0 ? "0" : days.stripTrailingZeros().toPlainString();
    }

    @Configuration
    static class Types {

        @Bean
        ApprovalType leaveRequest() {
            return new ApprovalType(REQUEST, "Leave", false, List.of(DAYS), List.of(StepDef.of(StepKind.REPORTING_MANAGER),
                    new StepDef(StepKind.ROLE, "HR_MANAGER", null, null, null, null, null)));
        }

        @Bean
        ApprovalType leaveCancellation() {
            return new ApprovalType(CANCELLATION, "Leave cancellation", false, List.of(DAYS),
                    List.of(StepDef.of(StepKind.REPORTING_MANAGER)));
        }

        @Bean
        NotificationType leaveCancelled() {
            return new NotificationType(CANCELLED_NOTICE, "Leave I approved was cancelled", "{name} cancelled leave: {dates}",
                    "{name} cancelled approved leave ({leave}) before it began: {dates}. Reason: {reason}",
                    List.of("name", "leave", "dates", "reason"));
        }

        @Bean
        NotificationType leaveEntered() {
            return new NotificationType(ENTERED_NOTICE, "HR entered leave", "Leave entered for {name}: {dates}",
                    "HR entered leave for {name} ({leave}): {dates}. It is approved. Reason: {reason}",
                    List.of("name", "leave", "dates", "reason"));
        }

        @Bean
        NotificationType leaveCancelledByHr() {
            return new NotificationType(CANCELLED_BY_HR_NOTICE, "HR cancelled leave", "Leave of {name} cancelled: {dates}",
                    "HR cancelled leave of {name} ({leave}): {dates}. Reason: {reason}",
                    List.of("name", "leave", "dates", "reason"));
        }

        @Bean
        NotificationType compOffExpiring() {
            return new NotificationType(EXPIRING_NOTICE, "My comp off is about to expire", "Use your {leave} by {date}",
                    "You have {days} days of {leave} that can be used up to and including {date}. After that they are lost.",
                    List.of("leave", "days", "date"));
        }

        @Bean
        NotificationType compOffTakenBack() {
            return new NotificationType(TAKEN_BACK_NOTICE, "Comp off was used but no longer earned (HR)",
                    "{leave} of {name} is below what was used",
                    "The work of {name} on {date} no longer counts, but its {leave} was already used. The balance is now {days} days."
                            + " The next day earned fills it, or you can correct it on the Leave tab.",
                    List.of("name", "leave", "date", "days"));
        }

        @Bean
        NotificationType leaveBalanceChanged() {
            return new NotificationType(BALANCE_NOTICE, "HR changed my leave balance", "Your leave balance was changed: {leave}",
                    "HR changed your balance of {leave} by {days} days. Reason: {reason}",
                    List.of("leave", "days", "reason"));
        }
    }
}
