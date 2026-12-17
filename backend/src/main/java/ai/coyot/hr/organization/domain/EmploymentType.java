package ai.coyot.hr.organization.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

@Audited("Employment type")
@Entity
@Table(name = "employment_types")
public class EmploymentType extends ListItem {
}
