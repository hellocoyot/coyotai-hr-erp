package ai.coyot.hr.employee.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;

/**
 * One period of a person's job, from {@code validFrom} to {@code validTo} (empty for the latest). A change adds a
 * row; only a change with the very same start date corrects a row.
 */
@Audited("Employee job")
@Entity
@Table(name = "employee_jobs")
public class EmployeeJob extends EmployeeRecord {

    public enum Status { ACTIVE, ON_NOTICE, EXITED }

    private UUID employeeId;
    private LocalDate validFrom;
    private LocalDate validTo;
    private UUID designationId;
    private UUID departmentId;
    private UUID locationId;
    private UUID legalEntityId;
    private UUID employmentTypeId;
    @Enumerated(EnumType.STRING)
    private Status employmentStatus;
    private UUID categoryId;
    private UUID gradeId;
    private UUID reportingManagerId;
    private Integer probationMonths;
    private LocalDate confirmationDate;
    private LocalDate contractEndDate;
    private Integer noticePeriodDays;
    private String reason;

    protected EmployeeJob() {
    }

    public EmployeeJob(UUID employeeId, LocalDate validFrom) {
        this.employeeId = employeeId;
        this.validFrom = validFrom;
    }

    /** True on {@code day}: it has started and has not been closed before that day. */
    public boolean appliesOn(LocalDate day) {
        return !validFrom.isAfter(day) && (validTo == null || !validTo.isBefore(day));
    }

    public UUID getEmployeeId() { return employeeId; }
    public LocalDate getValidFrom() { return validFrom; }
    public LocalDate getValidTo() { return validTo; }
    public void setValidTo(LocalDate value) { validTo = value; }
    public UUID getDesignationId() { return designationId; }
    public void setDesignationId(UUID value) { designationId = value; }
    public UUID getDepartmentId() { return departmentId; }
    public void setDepartmentId(UUID value) { departmentId = value; }
    public UUID getLocationId() { return locationId; }
    public void setLocationId(UUID value) { locationId = value; }
    public UUID getLegalEntityId() { return legalEntityId; }
    public void setLegalEntityId(UUID value) { legalEntityId = value; }
    public UUID getEmploymentTypeId() { return employmentTypeId; }
    public void setEmploymentTypeId(UUID value) { employmentTypeId = value; }
    public Status getEmploymentStatus() { return employmentStatus; }
    public void setEmploymentStatus(Status value) { employmentStatus = value; }
    public UUID getCategoryId() { return categoryId; }
    public void setCategoryId(UUID value) { categoryId = value; }
    public UUID getGradeId() { return gradeId; }
    public void setGradeId(UUID value) { gradeId = value; }
    public UUID getReportingManagerId() { return reportingManagerId; }
    public void setReportingManagerId(UUID value) { reportingManagerId = value; }
    public Integer getProbationMonths() { return probationMonths; }
    public void setProbationMonths(Integer value) { probationMonths = value; }
    public LocalDate getConfirmationDate() { return confirmationDate; }
    public void setConfirmationDate(LocalDate value) { confirmationDate = value; }
    public LocalDate getContractEndDate() { return contractEndDate; }
    public void setContractEndDate(LocalDate value) { contractEndDate = value; }
    public Integer getNoticePeriodDays() { return noticePeriodDays; }
    public void setNoticePeriodDays(Integer value) { noticePeriodDays = value; }
    public String getReason() { return reason; }
    public void setReason(String value) { reason = value; }
}
