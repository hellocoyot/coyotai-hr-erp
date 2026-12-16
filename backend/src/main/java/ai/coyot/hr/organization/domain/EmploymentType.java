package ai.coyot.hr.organization.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;

@Entity
@Table(name = "employment_types")
public class EmploymentType extends ListItem {
}
