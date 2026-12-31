package ai.coyot.hr.attendance.application;

import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.reports.ReportDefinition;
import ai.coyot.hr.reports.ReportException;
import ai.coyot.hr.tenancy.application.Permission;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What the attendance reports of step 2.9 share (docs/specs/2.9-reports-part-2.md): they read the saved days of the
 * people the signed-in person reaches, this month or at most 62 days.
 */
abstract class AttendanceReport implements ReportDefinition {

    static final String FROM = "From day (blank: the first of the month)";
    static final String TO = "Up to day (blank: the end of that month; at most 62 days)";

    final AttendanceDays days;
    final OrganizationLookup organization;
    private final Clock clock;
    private final String code;
    private final String label;

    AttendanceReport(AttendanceDays days, OrganizationLookup organization, Clock clock, String code, String label) {
        this.days = days;
        this.organization = organization;
        this.clock = clock;
        this.code = code;
        this.label = label;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public String label() {
        return label;
    }

    @Override
    public String module() {
        return "attendance";
    }

    @Override
    public Permission permission() {
        return Permission.ATTENDANCE_VIEW;
    }

    @Override
    public List<Filter> filters() {
        return AttendanceFilters.of(organization, FROM, TO);
    }

    LocalDate today() {
        return organization.today(clock.instant());
    }

    /** The people of the filters with their days, by name. */
    List<AttendanceDays.PersonDays> people(LocalDate from, LocalDate to, UUID branch, UUID department, UUID employee) {
        try {
            return days.forReport(from, to, branch, department, employee);
        } catch (AttendanceException e) {
            throw new ReportException(e.code());
        }
    }

    List<AttendanceDays.PersonDays> people(Map<String, String> filters) {
        var range = AttendanceFilters.month(filters, today());
        return people(range.from(), range.to(), AttendanceFilters.id(filters, "branch"), AttendanceFilters.id(filters, "department"),
                AttendanceFilters.id(filters, "employee"));
    }
}
