package ai.coyot.hr.organization.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;

@Entity
@Table(name = "grades")
public class Grade extends ListItem {
}
