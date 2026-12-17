package ai.coyot.hr.organization.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

@Audited("Category")
@Entity
@Table(name = "employee_categories")
public class EmployeeCategory extends ListItem {
}
