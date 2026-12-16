package ai.coyot.hr.organization.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;

@Entity
@Table(name = "designations")
public class Designation extends ListItem {
}
