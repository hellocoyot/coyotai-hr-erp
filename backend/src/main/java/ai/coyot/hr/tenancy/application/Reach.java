package ai.coyot.hr.tenancy.application;

import java.util.Set;
import java.util.UUID;

/**
 * How far a permission reaches when it comes only from roles limited to part of the company: the branches, legal
 * entities and departments whose people it covers (any one match is enough). A permission with no {@code Reach}
 * covers the whole company.
 */
public record Reach(Set<UUID> branches, Set<UUID> legalEntities, Set<UUID> departments) {

    /** True when a person whose job is in this branch, legal entity and department is covered. */
    public boolean covers(UUID branch, UUID legalEntity, UUID department) {
        return branches.contains(branch) || legalEntities.contains(legalEntity) || departments.contains(department);
    }
}
