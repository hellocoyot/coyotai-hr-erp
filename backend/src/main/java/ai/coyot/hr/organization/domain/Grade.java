package ai.coyot.hr.organization.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

@Audited("Grade")
@Entity
@Table(name = "grades")
public class Grade extends ListItem {
}
