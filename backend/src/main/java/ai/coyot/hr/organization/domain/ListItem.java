package ai.coyot.hr.organization.domain;

import jakarta.persistence.MappedSuperclass;

/** A simple named list entry such as a job title or grade. */
@MappedSuperclass
public abstract class ListItem extends OrganizationRecord {

    private int sortOrder;

    public int getSortOrder() {
        return sortOrder;
    }

    public void setSortOrder(int sortOrder) {
        this.sortOrder = sortOrder;
    }
}
