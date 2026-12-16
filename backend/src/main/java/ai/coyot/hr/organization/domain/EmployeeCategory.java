package ai.coyot.hr.organization.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;

@Entity
@Table(name = "employee_categories")
public class EmployeeCategory extends ListItem {
}
