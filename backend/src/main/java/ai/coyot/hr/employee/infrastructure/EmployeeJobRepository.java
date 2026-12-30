package ai.coyot.hr.employee.infrastructure;

import ai.coyot.hr.employee.domain.EmployeeJob;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface EmployeeJobRepository extends JpaRepository<EmployeeJob, UUID> {

    List<EmployeeJob> findByEmployeeIdOrderByValidFromAsc(UUID employeeId);

    /** The rows that apply on {@code day}, for these people (at most one each). */
    @Query("""
            select j from EmployeeJob j
            where j.employeeId in :employeeIds and j.validFrom <= :day and (j.validTo is null or j.validTo >= :day)
            """)
    List<EmployeeJob> applying(Collection<UUID> employeeIds, LocalDate day);

    /** Everyone with a job at this branch on {@code day} or later, also when they have moved or left since. */
    @Query("""
            select distinct j.employeeId from EmployeeJob j
            where j.locationId = :locationId and (j.validTo is null or j.validTo >= :day)
            """)
    List<UUID> atBranchSince(UUID locationId, LocalDate day);

    /** People whose job on {@code day} names this manager. */
    @Query("""
            select j from EmployeeJob j
            where j.reportingManagerId = :managerId and j.validFrom <= :day and (j.validTo is null or j.validTo >= :day)
              and j.employmentStatus <> ai.coyot.hr.employee.domain.EmployeeJob.Status.EXITED
            """)
    List<EmployeeJob> reportsOf(UUID managerId, LocalDate day);
}
