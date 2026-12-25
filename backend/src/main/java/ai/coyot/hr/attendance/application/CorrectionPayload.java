package ai.coyot.hr.attendance.application;

import ai.coyot.hr.attendance.domain.AttendanceCorrection;
import ai.coyot.hr.attendance.domain.AttendanceCorrectionLine;
import ai.coyot.hr.attendance.domain.AttendanceDay;
import ai.coyot.hr.attendance.domain.Punch;
import ai.coyot.hr.attendance.infrastructure.AttendanceCorrectionLineRepository;
import ai.coyot.hr.attendance.infrastructure.AttendanceDayRepository;
import ai.coyot.hr.attendance.infrastructure.PunchRepository;
import ai.coyot.hr.organization.application.OrganizationLookup;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** The facts shown to the person who decides a request: the day as it is now and what is asked. */
@Component
class CorrectionPayload {

    static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");

    private final AttendanceDayRepository days;
    private final PunchRepository punches;
    private final AttendanceCorrectionLineRepository lines;
    private final OrganizationLookup organization;
    private final ai.coyot.hr.attendance.infrastructure.ExtraShiftRepository extraShifts;

    CorrectionPayload(AttendanceDayRepository days, PunchRepository punches, AttendanceCorrectionLineRepository lines,
            OrganizationLookup organization, ai.coyot.hr.attendance.infrastructure.ExtraShiftRepository extraShifts) {
        this.extraShifts = extraShifts;
        this.days = days;
        this.punches = punches;
        this.lines = lines;
        this.organization = organization;
    }

    Map<String, String> of(AttendanceCorrection request) {
        var out = new LinkedHashMap<String, String>();
        out.put("Date", DATE.format(request.getWorkDate()));
        out.put("Request", request.getType() == AttendanceCorrection.Type.CORRECTION ? "Correction"
                : "Regularization: " + words(request.getEffect()));
        out.put("Day now", dayNow(request.getEmployeeId(), request.getWorkDate()));
        out.put("Punches now", punchesNow(request.getEmployeeId(), request.getWorkDate()));
        var asked = lines.findByCorrectionIdOrderByLocalAtAsc(request.getId()).stream()
                .map(line -> (line.getAction() == AttendanceCorrectionLine.Action.ADD ? "Add " : "Remove ")
                        + (line.getKind() == Punch.Kind.IN ? "in " : "out ") + CLOCK.format(line.getLocalAt())
                        + (line.getLocalAt().toLocalDate().isAfter(request.getWorkDate()) ? " (next day)"
                                : line.getLocalAt().toLocalDate().isBefore(request.getWorkDate()) ? " (day before)" : ""))
                .collect(Collectors.joining(", "));
        if (!asked.isEmpty()) {
            out.put("Asked", asked);
        }
        out.put("Reason", request.getReason());
        return out;
    }

    private String dayNow(UUID employeeId, LocalDate date) {
        var row = days.findByEmployeeIdAndWorkDate(employeeId, date).orElse(null);
        if (row == null) {
            return "Not calculated yet";
        }
        var text = words(row.getStatus()) + ", worked " + DailyAttendance.hours(row.getWorkedMinutes());
        if (row.getLateMinutes() > 0) {
            text += ", late " + row.getLateMinutes() + " min";
        }
        if (row.getEarlyMinutes() > 0) {
            text += ", left early " + row.getEarlyMinutes() + " min";
        }
        var extra = extraShifts.findByEmployeeIdAndWorkDateBetweenAndRemovedFalse(employeeId, date, date).stream()
                .mapToInt(ai.coyot.hr.attendance.domain.ExtraShift::getWorkedMinutes).sum();
        return extra > 0 ? text + ", extra shift " + DailyAttendance.hours(extra) : text;
    }

    private String punchesNow(UUID employeeId, LocalDate date) {
        var text = punches.findByEmployeeIdAndBusinessDateBetweenOrderByPunchedAtAscIdAsc(employeeId, date, date).stream()
                .filter(p -> !p.isCancelled())
                .map(p -> (p.getKind() == Punch.Kind.IN ? "In " : "Out ")
                        + CLOCK.format(p.getPunchedAt().atZone(zone(p.getLocationId()))))
                .collect(Collectors.joining(", "));
        return text.isEmpty() ? "None" : text;
    }

    private ZoneId zone(UUID locationId) {
        return locationId == null ? ZoneOffset.UTC
                : organization.timeZoneOf(locationId).map(ZoneId::of).orElse(ZoneOffset.UTC);
    }

    private static String words(Enum<?> value) {
        if (value == AttendanceCorrection.Effect.REMOVE_MARKS) {
            return "remove the late and left-early marks";
        }
        if (value == AttendanceCorrection.Effect.PRESENT) {
            return "count as present";
        }
        if (value == AttendanceCorrection.Effect.HALF_DAY) {
            return "count as half day";
        }
        var text = value.name().replace('_', ' ').toLowerCase(Locale.ENGLISH);
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    static boolean regularizable(AttendanceDay.Status status) {
        return status == AttendanceDay.Status.PRESENT || status == AttendanceDay.Status.HALF_DAY
                || status == AttendanceDay.Status.ABSENT || status == AttendanceDay.Status.MISSING_PUNCH
                || status == AttendanceDay.Status.NO_SHIFT;
    }
}
