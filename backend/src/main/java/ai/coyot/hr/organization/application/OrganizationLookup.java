package ai.coyot.hr.organization.application;

import ai.coyot.hr.organization.infrastructure.DepartmentRepository;
import ai.coyot.hr.organization.infrastructure.LegalEntityRepository;
import ai.coyot.hr.organization.infrastructure.LocationRepository;
import java.util.Collection;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Lets other modules check that ids belong to the current company. */
@Service
@Transactional(readOnly = true)
public class OrganizationLookup {

    private final LocationRepository locations;
    private final LegalEntityRepository legalEntities;
    private final DepartmentRepository departments;

    OrganizationLookup(LocationRepository locations, LegalEntityRepository legalEntities,
            DepartmentRepository departments) {
        this.locations = locations;
        this.legalEntities = legalEntities;
        this.departments = departments;
    }

    public boolean hasAllBranches(Collection<UUID> ids) {
        return locations.findAllById(ids).size() == ids.size();
    }

    public boolean hasAllLegalEntities(Collection<UUID> ids) {
        return legalEntities.findAllById(ids).size() == ids.size();
    }

    public boolean hasAllDepartments(Collection<UUID> ids) {
        return departments.findAllById(ids).size() == ids.size();
    }
}
