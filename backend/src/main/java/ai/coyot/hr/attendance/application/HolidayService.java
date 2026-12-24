package ai.coyot.hr.attendance.application;

import ai.coyot.hr.attendance.domain.Holiday;
import ai.coyot.hr.attendance.domain.HolidayCalendar;
import ai.coyot.hr.attendance.domain.LocationHolidayCalendar;
import ai.coyot.hr.attendance.infrastructure.HolidayCalendarRepository;
import ai.coyot.hr.attendance.infrastructure.HolidayRepository;
import ai.coyot.hr.attendance.infrastructure.LocationHolidayCalendarRepository;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Holiday calendars: a named list of holidays for one year, public or optional, which branches follow in which year.
 * HR (attendance.setup) keeps them. Nothing is deleted: a calendar is switched off and a holiday is taken out.
 */
@Service
public class HolidayService {

    static final int MOST_CALENDARS = 200;
    static final int MOST_HOLIDAYS = 100;

    /** Fixed-date national days of India, as a starting point. Festival dates move every year, so HR adds those. */
    private static final List<String[]> INDIA = List.of(
            new String[] {"01-26", "Republic Day"}, new String[] {"08-15", "Independence Day"},
            new String[] {"10-02", "Gandhi Jayanti"}, new String[] {"12-25", "Christmas"});

    /** A holiday as the branch's calendar gives it for a day. */
    public record HolidayInfo(String name, boolean optional) {
    }

    public record CalendarDetails(String name, int year, String country, int optionalLimit) {
    }

    @Schema(name = "HolidayCalendarView")
    public record CalendarView(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long version,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int year,
            String country,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int optionalLimit,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean sample,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean active,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int holidayCount,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<UUID> branchIds) {
    }

    public record HolidayDetails(LocalDate date, String name, boolean optional) {
    }

    @Schema(name = "HolidayView")
    public record HolidayView(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long version,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate date,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean optional) {
    }

    @Schema(name = "HolidayCopyResult")
    public record CopyResult(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int skipped) {
    }

    private final HolidayCalendarRepository calendars;
    private final HolidayRepository holidays;
    private final LocationHolidayCalendarRepository links;
    private final OrganizationLookup organization;
    private final TransactionTemplate transaction;
    private final Clock clock;
    private final ApplicationEventPublisher events;

    HolidayService(HolidayCalendarRepository calendars, HolidayRepository holidays,
            LocationHolidayCalendarRepository links, OrganizationLookup organization, TransactionTemplate transaction,
            Clock clock, ApplicationEventPublisher events) {
        this.events = events;
        this.calendars = calendars;
        this.holidays = holidays;
        this.links = links;
        this.organization = organization;
        this.transaction = transaction;
        this.clock = clock;
    }

    // ----- Setup → Holidays -----

    public List<CalendarView> list() {
        TenantContext.require(Permission.ATTENDANCE_SETUP);
        return transaction.execute(tx -> {
            var all = calendars.findAllByOrderByYearDescNameAscIdAsc();
            var ids = all.stream().map(HolidayCalendar::getId).toList();
            var counts = new HashMap<UUID, Integer>();
            holidays.findByCalendarIdInAndActiveTrueOrderByHolidayDateAsc(ids)
                    .forEach(h -> counts.merge(h.getCalendarId(), 1, Integer::sum));
            var branches = new HashMap<UUID, List<UUID>>();
            links.findAll().forEach(l -> branches.computeIfAbsent(l.getCalendarId(), k -> new ArrayList<>())
                    .add(l.getLocationId()));
            return all.stream().map(c -> new CalendarView(c.getId(), c.getVersion(), c.getName(), c.getYear(),
                    c.getCountry(), c.getOptionalLimit(), c.isSample(), c.isActive(), counts.getOrDefault(c.getId(), 0),
                    branches.getOrDefault(c.getId(), List.of()))).toList();
        });
    }

    public UUID saveCalendar(UUID id, Long version, CalendarDetails details) {
        var scope = TenantContext.require(Permission.ATTENDANCE_SETUP);
        var name = details.name() == null ? "" : details.name().strip();
        if (name.isEmpty() || name.length() > 100) {
            throw new AttendanceException("calendar.name");
        }
        if (details.year() < 2000 || details.year() > 2100) {
            throw new AttendanceException("calendar.year");
        }
        if (details.optionalLimit() < 0 || details.optionalLimit() > 30) {
            throw new AttendanceException("calendar.optional-limit");
        }
        var country = details.country() == null || details.country().isBlank() ? null
                : details.country().strip().toUpperCase();
        if (country != null && !country.matches("[A-Z]{2}")) {
            throw new AttendanceException("calendar.country");
        }
        try {
            return transaction.execute(tx -> {
                HolidayCalendar calendar;
                if (id == null) {
                    if (calendars.count() >= MOST_CALENDARS) {
                        throw new AttendanceException("calendar.too-many");
                    }
                    calendar = new HolidayCalendar();
                    calendar.setYear(details.year());
                } else {
                    calendar = find(id);
                    if (!calendar.getVersion().equals(version)) {
                        throw new AttendanceException("record.changed");
                    }
                    if (calendar.getYear() != details.year()) {
                        // Holidays and branch links belong to a year; copy the calendar to move it to another year.
                        throw new AttendanceException("calendar.year-fixed");
                    }
                }
                calendar.setName(name);
                calendar.setCountry(country);
                calendar.setOptionalLimit(details.optionalLimit());
                calendar.touch(scope.userId(), clock.instant());
                return calendars.saveAndFlush(calendar).getId();
            });
        } catch (DataIntegrityViolationException e) {
            throw new AttendanceException("calendar.name-taken");
        }
    }

    public void setCalendarActive(UUID id, boolean active) {
        var scope = TenantContext.require(Permission.ATTENDANCE_SETUP);
        transaction.executeWithoutResult(tx -> {
            var calendar = find(id);
            if (!active && !links.findByCalendarId(id).isEmpty()) {
                throw new AttendanceException("calendar.in-use");
            }
            calendar.setActive(active);
            calendar.touch(scope.userId(), clock.instant());
        });
    }

    /** HR has checked a starting (sample) list: it stops being marked SAMPLE. */
    public void confirm(UUID id) {
        var scope = TenantContext.require(Permission.ATTENDANCE_SETUP);
        transaction.executeWithoutResult(tx -> {
            var calendar = find(id);
            calendar.setSample(false);
            calendar.touch(scope.userId(), clock.instant());
        });
    }

    /** Starts a calendar for {@code year} from the sample list of India's fixed national days, marked SAMPLE. */
    public UUID addSample(int year) {
        var scope = TenantContext.require(Permission.ATTENDANCE_SETUP);
        if (year < 2000 || year > 2100) {
            throw new AttendanceException("calendar.year");
        }
        try {
            return transaction.execute(tx -> {
                var calendar = new HolidayCalendar();
                calendar.setName("India national days");
                calendar.setYear(year);
                calendar.setCountry("IN");
                calendar.setOptionalLimit(2);
                calendar.setSample(true);
                calendar.touch(scope.userId(), clock.instant());
                var saved = calendars.saveAndFlush(calendar);
                for (var day : INDIA) {
                    var holiday = new Holiday(saved.getId(), LocalDate.parse(year + "-" + day[0]));
                    holiday.setName(day[1]);
                    holiday.touch(scope.userId(), clock.instant());
                    holidays.save(holiday);
                }
                return saved.getId();
            });
        } catch (DataIntegrityViolationException e) {
            throw new AttendanceException("calendar.name-taken");
        }
    }

    /** A copy for the next year with the same dates (festival dates move, so HR checks them). */
    public CopyResult copyToNextYear(UUID id) {
        var scope = TenantContext.require(Permission.ATTENDANCE_SETUP);
        try {
            return transaction.execute(tx -> {
                var source = find(id);
                if (calendars.count() >= MOST_CALENDARS) {
                    throw new AttendanceException("calendar.too-many");
                }
                var copy = new HolidayCalendar();
                copy.setName(source.getName());
                copy.setYear(source.getYear() + 1);
                copy.setCountry(source.getCountry());
                copy.setOptionalLimit(source.getOptionalLimit());
                copy.setSample(source.isSample());
                copy.touch(scope.userId(), clock.instant());
                var saved = calendars.saveAndFlush(copy);
                var skipped = 0;
                for (var holiday : holidays.findByCalendarIdOrderByHolidayDateAscIdAsc(id)) {
                    if (!holiday.isActive()) {
                        continue;
                    }
                    var date = holiday.getHolidayDate();
                    if (date.getMonthValue() == 2 && date.getDayOfMonth() == 29
                            && !java.time.Year.isLeap(source.getYear() + 1L)) {
                        skipped++; // 29 February has no date next year
                        continue;
                    }
                    var next = new Holiday(saved.getId(), date.withYear(source.getYear() + 1));
                    next.setName(holiday.getName());
                    next.setOptional(holiday.isOptional());
                    next.touch(scope.userId(), clock.instant());
                    holidays.save(next);
                }
                return new CopyResult(saved.getId(), skipped);
            });
        } catch (DataIntegrityViolationException e) {
            throw new AttendanceException("calendar.name-taken");
        }
    }

    // ----- holidays inside a calendar -----

    public List<HolidayView> holidays(UUID calendarId) {
        TenantContext.require(Permission.ATTENDANCE_SETUP);
        return transaction.execute(tx -> {
            find(calendarId);
            return holidays.findByCalendarIdOrderByHolidayDateAscIdAsc(calendarId).stream()
                    .filter(Holiday::isActive)
                    .map(h -> new HolidayView(h.getId(), h.getVersion(), h.getHolidayDate(), h.getName(),
                            h.isOptional())).toList();
        });
    }

    /** Adds a holiday (id empty) or changes one. A date taken out earlier is brought back when added again. */
    public UUID saveHoliday(UUID calendarId, UUID id, Long version, HolidayDetails details) {
        var scope = TenantContext.require(Permission.ATTENDANCE_SETUP);
        var name = details.name() == null ? "" : details.name().strip();
        if (name.isEmpty() || name.length() > 100) {
            throw new AttendanceException("holiday.name");
        }
        if (details.date() == null) {
            throw new AttendanceException("holiday.date");
        }
        try {
            return transaction.execute(tx -> {
                var calendar = find(calendarId);
                if (details.date().getYear() != calendar.getYear()) {
                    throw new AttendanceException("holiday.year");
                }
                var sameDay = holidays.findByCalendarIdAndHolidayDate(calendarId, details.date());
                Holiday holiday;
                if (id == null) {
                    holiday = sameDay.orElse(null);
                    if (holiday != null && holiday.isActive()) {
                        throw new AttendanceException("holiday.date-taken");
                    }
                    if (holiday == null) {
                        if (holidays.findByCalendarIdOrderByHolidayDateAscIdAsc(calendarId).stream()
                                .filter(Holiday::isActive).count() >= MOST_HOLIDAYS) {
                            throw new AttendanceException("holiday.too-many");
                        }
                        holiday = new Holiday(calendarId, details.date());
                    } else {
                        holiday.setActive(true);
                    }
                } else {
                    holiday = holidays.findById(id).filter(h -> h.getCalendarId().equals(calendarId))
                            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
                    if (!holiday.getVersion().equals(version)) {
                        throw new AttendanceException("record.changed");
                    }
                    if (sameDay.isPresent() && !sameDay.get().getId().equals(id)) {
                        throw new AttendanceException("holiday.date-taken");
                    }
                    if (!holiday.getHolidayDate().equals(details.date())) {
                        // The date belongs to the row; a new date is a new row and the old one is taken out.
                        holiday.setActive(false);
                        holiday.touch(scope.userId(), clock.instant());
                        holidays.saveAndFlush(holiday);
                        holiday = new Holiday(calendarId, details.date());
                    }
                }
                var dates = new HashSet<LocalDate>();
                if (id != null) {
                    // The row being changed (or just taken out) may move a public holiday off its old date.
                    holidays.findById(id).filter(h -> !h.isOptional()).ifPresent(h -> dates.add(h.getHolidayDate()));
                }
                var publicNow = !details.optional();
                if (publicNow || (holiday.getId() != null && !holiday.isOptional())) {
                    dates.add(details.date());
                }
                holiday.setName(name);
                holiday.setOptional(details.optional());
                holiday.touch(scope.userId(), clock.instant());
                var saved = holidays.saveAndFlush(holiday).getId();
                changed(calendarId, dates);
                return saved;
            });
        } catch (DataIntegrityViolationException e) {
            throw new AttendanceException("holiday.date-taken");
        }
    }

    public void removeHoliday(UUID calendarId, UUID id) {
        var scope = TenantContext.require(Permission.ATTENDANCE_SETUP);
        transaction.executeWithoutResult(tx -> {
            var holiday = holidays.findById(id).filter(h -> h.getCalendarId().equals(calendarId))
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            holiday.setActive(false);
            holiday.touch(scope.userId(), clock.instant());
            holidays.flush();
            if (!holiday.isOptional()) {
                changed(calendarId, java.util.Set.of(holiday.getHolidayDate()));
            }
        });
    }

    /** Tells the attendance calculation that public holidays of the branches on a calendar changed. */
    private void changed(UUID calendarId, java.util.Set<LocalDate> dates) {
        var branches = links.findByCalendarId(calendarId).stream().map(LocationHolidayCalendar::getLocationId)
                .collect(Collectors.toSet());
        if (!branches.isEmpty() && !dates.isEmpty()) {
            events.publishEvent(new HolidaysChanged(branches, dates));
        }
    }

    private java.util.Set<LocalDate> publicDates(UUID calendarId) {
        return holidays.findByCalendarIdOrderByHolidayDateAscIdAsc(calendarId).stream()
                .filter(h -> h.isActive() && !h.isOptional()).map(Holiday::getHolidayDate).collect(Collectors.toSet());
    }

    // ----- which branches follow which calendar -----

    /**
     * The branches that follow this calendar in its year. A branch already on another calendar that year moves here;
     * branches left out stop following it.
     */
    public void setBranches(UUID calendarId, List<UUID> branchIds) {
        var scope = TenantContext.require(Permission.ATTENDANCE_SETUP);
        var wanted = new HashSet<>(branchIds == null ? List.<UUID>of() : branchIds);
        transaction.executeWithoutResult(tx -> {
            var calendar = find(calendarId);
            if (!calendar.isActive() && !wanted.isEmpty()) {
                throw new AttendanceException("calendar.switched-off");
            }
            if (!wanted.isEmpty() && !organization.hasAllBranches(wanted)) {
                throw new AttendanceException("calendar.branch");
            }
            var moved = new HashSet<UUID>();
            var dates = new HashSet<>(publicDates(calendarId));
            for (var link : links.findByCalendarId(calendarId)) {
                if (!wanted.remove(link.getLocationId())) {
                    moved.add(link.getLocationId());
                    links.delete(link);
                }
            }
            links.flush();
            for (var branchId : wanted) {
                var link = links.findByLocationIdAndYear(branchId, (short) calendar.getYear())
                        .orElseGet(() -> new LocationHolidayCalendar(branchId, calendar.getYear()));
                if (link.getCalendarId() != null) {
                    dates.addAll(publicDates(link.getCalendarId()));
                }
                moved.add(branchId);
                link.setCalendarId(calendarId);
                link.touch(scope.userId(), clock.instant());
                links.save(link);
            }
            links.flush();
            if (!moved.isEmpty() && !dates.isEmpty()) {
                events.publishEvent(new HolidaysChanged(moved, dates));
            }
        });
    }

    // ----- for the day rules and the self-service page -----

    /**
     * The holidays that apply to a branch from {@code from} to {@code to}, by date. Several years can be asked at
     * once. A branch with no calendar for a year has no holidays in it.
     */
    public Map<LocalDate, HolidayInfo> forBranch(UUID locationId, LocalDate from, LocalDate to) {
        var years = new HashSet<Short>();
        for (var year = from.getYear(); year <= to.getYear(); year++) {
            years.add((short) year);
        }
        var found = links.findByLocationIdAndYearIn(locationId, years);
        var active = calendars.findAllById(found.stream().map(LocationHolidayCalendar::getCalendarId).toList()).stream()
                .filter(HolidayCalendar::isActive).map(HolidayCalendar::getId).collect(Collectors.toSet());
        var out = new HashMap<LocalDate, HolidayInfo>();
        holidays.findByCalendarIdInAndActiveTrueOrderByHolidayDateAsc(active).stream()
                .filter(h -> !h.getHolidayDate().isBefore(from) && !h.getHolidayDate().isAfter(to))
                .forEach(h -> out.put(h.getHolidayDate(), new HolidayInfo(h.getName(), h.isOptional())));
        return out;
    }

    /** The calendar a branch follows in a year, with its optional-holiday limit, when it has one. */
    public java.util.Optional<HolidayCalendar> calendarOf(UUID locationId, int year) {
        return links.findByLocationIdAndYear(locationId, (short) year)
                .flatMap(l -> calendars.findById(l.getCalendarId())).filter(HolidayCalendar::isActive);
    }

    private HolidayCalendar find(UUID id) {
        return calendars.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
}
