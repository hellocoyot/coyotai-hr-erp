package ai.coyot.hr.employee.application;

import ai.coyot.hr.employee.domain.Employee;
import ai.coyot.hr.employee.domain.EmployeeJob;
import java.time.LocalDate;

/** Date rules about a job that more than one screen needs, kept in one place so the screens always agree. */
final class JobDates {

    private JobDates() {
    }

    /** The confirmation date if HR set one, otherwise joining date plus the job's probation months; none if neither. */
    static LocalDate probationEnd(Employee employee, EmployeeJob job) {
        if (job == null) {
            return null;
        }
        if (job.getConfirmationDate() != null) {
            return job.getConfirmationDate();
        }
        var months = job.getProbationMonths();
        var joined = employee.getDateOfJoining();
        return months == null || months <= 0 || joined == null ? null : joined.plusMonths(months);
    }
}
