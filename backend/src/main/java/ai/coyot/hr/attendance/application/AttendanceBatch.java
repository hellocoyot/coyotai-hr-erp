package ai.coyot.hr.attendance.application;

import ai.coyot.hr.attendance.domain.AttendanceAlertSent;
import ai.coyot.hr.attendance.domain.AttendanceDay;
import ai.coyot.hr.attendance.domain.Punch;
import ai.coyot.hr.attendance.infrastructure.AttendanceAlertSentRepository;
import ai.coyot.hr.attendance.infrastructure.AttendanceDayRepository;
import ai.coyot.hr.attendance.infrastructure.PunchRepository;
import ai.coyot.hr.employee.application.PeopleLookup;
import ai.coyot.hr.notification.Notice;
import ai.coyot.hr.notification.NotificationType;
import ai.coyot.hr.notification.Notifications;
import ai.coyot.hr.organization.application.OrganizationLookup;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The work of the two scheduled jobs, for the current company: calculate the days that have closed, and send the
 * missing-punch alerts. One person failing never stops the others.
 */
@Service
public class AttendanceBatch {

    private static final Logger LOG = LoggerFactory.getLogger(AttendanceBatch.class);
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");
    /** An alert is only sent while it is still useful. */
    private static final Duration OUT_ALERT_WINDOW = Duration.ofHours(12);

    private final PeopleLookup people;
    private final DailyAttendance daily;
    private final AttendanceDayRepository days;
    private final PunchRepository punches;
    private final AttendanceAlertSentRepository sent;
    private final WorkCalendar calendar;
    private final AttendanceRules rules;
    private final OrganizationLookup organization;
    private final Notifications notifications;
    private final TransactionTemplate transaction;
    private final Clock clock;
    private final ObjectProvider<LeaveOnDays> leave;

    AttendanceBatch(PeopleLookup people, DailyAttendance daily, AttendanceDayRepository days, PunchRepository punches,
            AttendanceAlertSentRepository sent, WorkCalendar calendar, AttendanceRules rules,
            OrganizationLookup organization, Notifications notifications, TransactionTemplate transaction, Clock clock,
            ObjectProvider<LeaveOnDays> leave, AttendanceStarts starts) {
        this.leave = leave;
        this.starts = starts;
        this.people = people;
        this.daily = daily;
        this.days = days;
        this.punches = punches;
        this.sent = sent;
        this.calendar = calendar;
        this.rules = rules;
        this.organization = organization;
        this.notifications = notifications;
        this.transaction = transaction;
        this.clock = clock;
    }

    private final AttendanceStarts starts;

    /** How far back a day may still have been open when it was last calculated: a night shift ends on the next day. */
    private static final int DAYS_STILL_ENDING = 2;

    /**
     * Calculates everything that is still open for each person: from the last calculated day (or their first punch the
     * first time) and any day still "in progress", up to today. The last days are calculated again, because someone
     * who punched out had their result before the day was over, and overtime only counts once it is. Returns the
     * number of days written.
     */
    public int calculateClosedDays() {
        var today = clock.instant().atZone(ZoneOffset.UTC).toLocalDate().plusDays(1);
        var ids = transaction.execute(tx -> people.allEmployeeIds());
        var written = 0;
        for (var id : ids) {
            try {
                written += transaction.execute(tx -> calculateFor(id, today));
            } catch (RuntimeException e) {
                LOG.error("Attendance calculation failed for employee {}", id, e);
            }
        }
        return written;
    }

    private int calculateFor(UUID employeeId, LocalDate end) {
        LocalDate start;
        var last = days.findFirstByEmployeeIdOrderByWorkDateDesc(employeeId);
        if (last.isPresent()) {
            var latest = last.get().getWorkDate();
            // Only days that have a result: the days before someone's first punch stay empty.
            start = days.findByEmployeeIdAndWorkDateBetweenOrderByWorkDateAsc(employeeId, latest.minusDays(DAYS_STILL_ENDING), latest)
                    .getFirst().getWorkDate();
            var open = days.findFirstByEmployeeIdAndStatusOrderByWorkDateAsc(employeeId, AttendanceDay.Status.IN_PROGRESS);
            if (open.isPresent() && open.get().getWorkDate().isBefore(start)) {
                start = open.get().getWorkDate();
            }
        } else {
            start = punches.findFirstByEmployeeIdAndCancelledFalseOrderByBusinessDateAscPunchedAtAsc(employeeId)
                    .map(Punch::getBusinessDate).orElse(end.minusDays(2));
        }
        if (end.minusDays(WorkCalendar.MOST_DAYS - 10).isAfter(start)) {
            start = end.minusDays(WorkCalendar.MOST_DAYS - 10);
        }
        return start.isAfter(end) ? 0 : daily.recalculate(employeeId, start, end);
    }

    /** Sends the "you have not punched in / out" alerts that are due now. Returns how many were sent. */
    public int sendAlerts() {
        var now = clock.instant();
        var utc = now.atZone(ZoneOffset.UTC).toLocalDate();
        var settings = transaction.execute(tx -> rules.current());
        var count = 0;
        for (var id : transaction.execute(tx -> people.allEmployeeIds())) {
            try {
                count += transaction.execute(tx -> alertsFor(id, utc, settings.getMissingInAlertMinutes(),
                        settings.getMissingOutAlertMinutes()));
            } catch (RuntimeException e) {
                LOG.error("Attendance alerts failed for employee {}", id, e);
            }
        }
        return count;
    }

    private int alertsFor(UUID employeeId, LocalDate utc, int inMinutes, int outMinutes) {
        var user = people.userIdOf(employeeId);
        if (user.isEmpty()) {
            return 0;
        }
        var now = clock.instant();
        var count = 0;
        var from = utc.minusDays(1);
        var to = utc.plusDays(1);
        var employed = people.employedDays(employeeId, from, to);
        var all = calendar.days(employeeId, from.minusDays(1), to.plusDays(1));
        var onLeave = leave.stream().findFirst().map(l -> l.approved(employeeId, from, to)).orElse(Map.of());
        var startDates = starts.dates();
        for (var i = 1; i < all.size() - 1; i++) {
            var day = all.get(i);
            if (startDates.isBefore(day.locationId(), day.date())) {
                continue;
            }
            var extra = Duty.last(Duty.extras(day));
            var shift = day.shift();
            // On a weekly off or holiday only the punch-out reminder applies, and only to someone who punched in.
            var working = day.kind() == WorkCalendar.Kind.WORKING;
            if (shift == null || shift.flexible() || day.halfDayOff() || !employed.contains(day.date())
                    || day.locationId() == null) {
                continue;
            }
            var zone = zone(day.locationId());
            if (zone == null) {
                continue;
            }
            var start = day.date().atTime(shift.startTime()).atZone(zone).toInstant();
            var endDate = shift.crossesMidnight() ? day.date().plusDays(1) : day.date();
            var end = endDate.atTime(shift.endTime()).atZone(zone).toInstant();
            var mine = punches.findByEmployeeIdAndBusinessDateBetweenOrderByPunchedAtAscIdAsc(employeeId, day.date(), day.date())
                    .stream().filter(p -> !p.isCancelled()).toList();
            var ownEnd = end;
            // The reminder waits for the end of the extra work; on a day off only the work that was asked for has hours.
            if (extra != null && (!working || extra.end().atZone(zone).toInstant().isAfter(end))) {
                end = extra.end().atZone(zone).toInstant();
            }
            // Somebody may still be in from the day before, or stay on into the next day's shift: no reminder for that.
            var stayedIn = Duty.following(all.get(i - 1), day) != null && isIn(employeeId, day.date().minusDays(1));
            var staysOn = Duty.following(day, all.get(i + 1)) != null;
            if (staysOn) {
                end = Duty.last(Duty.expected(all.get(i + 1))).end().atZone(zone).toInstant();
            }
            var dueIn = start.plus(Duration.ofMinutes(inMinutes));
            // Nobody is asked to punch in for a morning, or a whole day, of leave.
            var away = onLeave.containsKey(day.date()) && onLeave.get(day.date()).firstHalf();
            if (working && !away && !now.isBefore(dueIn) && now.isBefore(ownEnd) && mine.isEmpty() && !stayedIn
                    && !sent.existsByEmployeeIdAndWorkDateAndKind(employeeId, day.date(), AttendanceAlertSent.Kind.MISSING_IN)) {
                remember(employeeId, day.date(), AttendanceAlertSent.Kind.MISSING_IN);
                notifications.send(new Notice(user.get(), "attendance.missing-in",
                        Map.of("time", CLOCK.format(start.atZone(zone))), "/me/punch"));
                count++;
            }
            // Someone who came in on a day off after the usual end is reminded that long after punching in.
            var lastIn = mine.isEmpty() ? null : mine.getLast().getPunchedAt();
            var dueOut = (!working && lastIn != null && lastIn.isAfter(end) ? lastIn : end)
                    .plus(Duration.ofMinutes(outMinutes));
            if (!now.isBefore(dueOut) && now.isBefore(dueOut.plus(OUT_ALERT_WINDOW)) && !mine.isEmpty()
                    && mine.getLast().getKind() == Punch.Kind.IN && !(staysOn && punchedOutOn(employeeId, day.date().plusDays(1)))
                    && !sent.existsByEmployeeIdAndWorkDateAndKind(employeeId, day.date(), AttendanceAlertSent.Kind.MISSING_OUT)) {
                remember(employeeId, day.date(), AttendanceAlertSent.Kind.MISSING_OUT);
                notifications.send(new Notice(user.get(), "attendance.missing-out",
                        Map.of("time", CLOCK.format(end.atZone(zone))), "/me/punch"));
                count++;
            }
        }
        return count;
    }

    private boolean isIn(UUID employeeId, LocalDate date) {
        return punches.findByEmployeeIdAndBusinessDateBetweenOrderByPunchedAtAscIdAsc(employeeId, date, date).stream()
                .filter(p -> !p.isCancelled()).reduce((a, b) -> b).filter(p -> p.getKind() == Punch.Kind.IN).isPresent();
    }

    /** The day's first punch is a punch-out: it closed the duty of the day before. */
    private boolean punchedOutOn(UUID employeeId, LocalDate date) {
        return punches.findByEmployeeIdAndBusinessDateBetweenOrderByPunchedAtAscIdAsc(employeeId, date, date).stream()
                .filter(p -> !p.isCancelled()).findFirst().filter(p -> p.getKind() == Punch.Kind.OUT).isPresent();
    }

    private void remember(UUID employeeId, LocalDate date, AttendanceAlertSent.Kind kind) {
        var row = new AttendanceAlertSent(employeeId, date, kind);
        row.touch(null, clock.instant());
        sent.saveAndFlush(row);
    }

    private ZoneId zone(UUID locationId) {
        try {
            return organization.timeZoneOf(locationId).map(ZoneId::of).orElse(null);
        } catch (DateTimeException e) {
            return null;
        }
    }

    /** The two alert wordings. People can switch the email copy on in their notification settings. */
    @Configuration
    static class Types {

        @Bean
        NotificationType missingIn() {
            return new NotificationType("attendance.missing-in", "I have not punched in",
                    "You have not punched in yet",
                    "Your shift started at {time} and there is no punch-in for you today. Please punch in, or ask HR to add it.",
                    List.of("time"), false);
        }

        @Bean
        NotificationType missingOut() {
            return new NotificationType("attendance.missing-out", "I have not punched out",
                    "You have not punched out",
                    "Your shift ended at {time} and you have not punched out. Please ask HR to add your punch-out.",
                    List.of("time"), false);
        }
    }
}
