package ai.coyot.hr.organization.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

@Audited("Job title")
@Entity
@Table(name = "designations")
public class Designation extends ListItem {
}
