package ai.coyot.hr.employee.application;

import ai.coyot.hr.employee.infrastructure.EmployeeJobRepository;
import ai.coyot.hr.employee.domain.EmployeeJob;
import ai.coyot.hr.organization.application.OrganizationLookup;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** The number of people in each department. */
@Component
class DepartmentHeadcountReport extends HeadcountReport {

    DepartmentHeadcountReport(EmployeeService employees, EmployeeJobRepository jobRows, OrganizationLookup organization,
            EmployeeAccess access, TransactionTemplate transaction) {
        super(employees, jobRows, organization, access, transaction, "department-wise", "Employees by department",
                "Department", EmployeeJob::getDepartmentId, organization::departmentNames);
    }

    @Override
    public List<Filter> filters() {
        return List.of(
                new Filter("branch", "Branch", FilterType.SELECT, EmployeeReport.options(organization.branchesByName())),
                legalEntityFilter());
    }
}
