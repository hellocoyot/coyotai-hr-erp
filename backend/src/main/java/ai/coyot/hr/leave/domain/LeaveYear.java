package ai.coyot.hr.leave.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** The first month of a legal company's leave year, from {@code validFrom} on (the 1st of that month). */
@Audited("Leave year")
@Entity
@Table(name = "leave_years")
public class LeaveYear extends LeaveRecord {

    /** The date of a choice made before the legal company has any policy: it counts for all time. */
    public static final LocalDate BEGINNING = LocalDate.of(1900, 1, 1);

    private UUID legalEntityId;
    private LocalDate validFrom;
    private short startMonth;

    protected LeaveYear() {
    }

    public LeaveYear(UUID legalEntityId, LocalDate validFrom, int startMonth) {
        this.legalEntityId = legalEntityId;
        this.validFrom = validFrom;
        this.startMonth = (short) startMonth;
    }

    /** The leave year a day falls in. {@code rows}: the legal company's choices, oldest first; none means January. */
    public static LeaveCredits.Period periodOf(List<LeaveYear> rows, LocalDate day) {
        var month = monthOn(rows, day);
        var start = LocalDate.of(day.getYear(), month, 1);
        if (start.isAfter(day)) {
            start = start.minusYears(1);
        }
        var end = start.plusYears(1).minusDays(1);
        for (var row : rows) {
            // The year that is running when the first month changes ends the day before the change.
            if (row.validFrom.isAfter(day) && !row.validFrom.isAfter(end)) {
                end = row.validFrom.minusDays(1);
                break;
            }
        }
        return new LeaveCredits.Period(start, end);
    }

    /** The first month in force on a day; January when nothing was chosen. */
    public static int monthOn(List<LeaveYear> rows, LocalDate day) {
        return rows.stream().filter(r -> !r.validFrom.isAfter(day)).reduce((a, b) -> b).map(r -> (int) r.startMonth)
                .orElse(1);
    }

    public UUID getLegalEntityId() { return legalEntityId; }
    public LocalDate getValidFrom() { return validFrom; }
    public int getStartMonth() { return startMonth; }
    public void setStartMonth(int value) { startMonth = (short) value; }
}
