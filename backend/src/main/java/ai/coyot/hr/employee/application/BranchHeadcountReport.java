package ai.coyot.hr.employee.application;

import ai.coyot.hr.employee.domain.EmployeeJob;
import ai.coyot.hr.employee.infrastructure.EmployeeJobRepository;
import ai.coyot.hr.organization.application.OrganizationLookup;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** The number of people in each branch. */
@Component
class BranchHeadcountReport extends HeadcountReport {

    BranchHeadcountReport(EmployeeService employees, EmployeeJobRepository jobRows, OrganizationLookup organization,
            EmployeeAccess access, TransactionTemplate transaction) {
        super(employees, jobRows, organization, access, transaction, "branch-wise", "Employees by branch", "Branch",
                EmployeeJob::getLocationId, organization::branchNames);
    }

    @Override
    public List<Filter> filters() {
        return List.of(
                new Filter("department", "Department", FilterType.SELECT, EmployeeReport.options(organization.departmentsByName())),
                legalEntityFilter());
    }
}
