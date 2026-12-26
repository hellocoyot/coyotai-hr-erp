package ai.coyot.hr.organization.application;

import ai.coyot.hr.organization.domain.OrganizationRecord;
import ai.coyot.hr.organization.infrastructure.DepartmentRepository;
import ai.coyot.hr.organization.infrastructure.DesignationRepository;
import ai.coyot.hr.organization.infrastructure.EmployeeCategoryRepository;
import ai.coyot.hr.organization.infrastructure.EmploymentTypeRepository;
import ai.coyot.hr.organization.infrastructure.GradeRepository;
import ai.coyot.hr.organization.infrastructure.LegalEntityRepository;
import ai.coyot.hr.organization.infrastructure.LocationRepository;
import ai.coyot.hr.organization.infrastructure.WeeklyOffRepository;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Lets other modules check that ids belong to the current company, and find names and branch details. */
@Service
@Transactional(readOnly = true)
public class OrganizationLookup {

    /** A branch with the legal entity it belongs to. */
    public record Branch(UUID id, String name, boolean active, UUID legalEntityId, String currency) {
    }

    /** Where a branch is: its time zone, its map point (empty when none was set) and the allowed distance in metres. */
    public record BranchPlace(UUID id, String name, boolean active, String timeZone, java.math.BigDecimal latitude,
            java.math.BigDecimal longitude, int radiusMetres) {

        public boolean hasPoint() {
            return latitude != null && longitude != null;
        }
    }

    /** What a letterhead needs from a legal entity. */
    public record LegalEntityInfo(UUID id, String name, String address, String letterhead) {
    }

    private final LocationRepository locations;
    private final LegalEntityRepository legalEntities;
    private final DepartmentRepository departments;
    private final DesignationRepository designations;
    private final GradeRepository grades;
    private final EmployeeCategoryRepository categories;
    private final EmploymentTypeRepository employmentTypes;
    private final WeeklyOffRepository weeklyOffs;

    OrganizationLookup(LocationRepository locations, LegalEntityRepository legalEntities,
            DepartmentRepository departments, DesignationRepository designations, GradeRepository grades,
            EmployeeCategoryRepository categories, EmploymentTypeRepository employmentTypes,
            WeeklyOffRepository weeklyOffs) {
        this.weeklyOffs = weeklyOffs;
        this.locations = locations;
        this.legalEntities = legalEntities;
        this.departments = departments;
        this.designations = designations;
        this.grades = grades;
        this.categories = categories;
        this.employmentTypes = employmentTypes;
    }

    /** The branch's weekly-off pattern with all its dated versions. */
    public WeeklyOffHistory weeklyOffs(UUID locationId) {
        return WeeklyOffHistory.of(weeklyOffs.findByLocationId(locationId));
    }

    /** The branch's time zone, when it exists in the current company. */
    public Optional<String> timeZoneOf(UUID locationId) {
        return locations.findById(locationId).map(l -> l.getTimeZone());
    }

    /**
     * Today for the company: the latest date it is in any of its branches (UTC when it has none), so a change that
     * counts "from today" never reaches a day that has already ended somewhere.
     */
    public java.time.LocalDate today(java.time.Instant now) {
        return locations.findAll().stream().map(l -> dateIn(l.getTimeZone(), now)).max(java.time.LocalDate::compareTo)
                .orElseGet(() -> dateIn("UTC", now));
    }

    /** Today on the branch's own clock. */
    public java.time.LocalDate todayAt(UUID locationId, java.time.Instant now) {
        return dateIn(timeZoneOf(locationId).orElse("UTC"), now);
    }

    private static java.time.LocalDate dateIn(String timeZone, java.time.Instant now) {
        try {
            return now.atZone(java.time.ZoneId.of(timeZone)).toLocalDate();
        } catch (java.time.DateTimeException | NullPointerException e) {
            return now.atZone(java.time.ZoneOffset.UTC).toLocalDate();
        }
    }

    /** The place of one branch of the current company. */
    public Optional<BranchPlace> place(UUID locationId) {
        return locations.findById(locationId).map(OrganizationLookup::place);
    }

    /** The place of every branch of the current company, by name. */
    public java.util.List<BranchPlace> places() {
        return locations.findAll().stream().map(OrganizationLookup::place)
                .sorted(java.util.Comparator.comparing((BranchPlace b) -> b.name().toLowerCase())
                        .thenComparing(BranchPlace::id))
                .toList();
    }

    private static BranchPlace place(ai.coyot.hr.organization.domain.Location l) {
        return new BranchPlace(l.getId(), l.getName(), l.isActive(), l.getTimeZone(), l.getLatitude(),
                l.getLongitude(), l.getRadiusM());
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

    /** The branch (of the current company) with its legal entity and that entity's currency. */
    public Optional<Branch> branch(UUID id) {
        return locations.findById(id).flatMap(l -> legalEntities.findById(l.getLegalEntityId())
                .map(e -> new Branch(l.getId(), l.getName(), l.isActive(), e.getId(), e.getCurrency())));
    }

    public Optional<LegalEntityInfo> legalEntity(UUID id) {
        return legalEntities.findById(id)
                .map(e -> new LegalEntityInfo(e.getId(), e.getName(), e.getAddress(), e.getLetterhead()));
    }

    /** The legal entity's country (ISO 3166 two-letter code). */
    public Optional<String> countryOfLegalEntity(UUID id) {
        return legalEntities.findById(id).map(e -> e.getCountryCode());
    }

    /** The legal entity's currency (ISO 4217 code). */
    public Optional<String> currencyOfLegalEntity(UUID id) {
        return legalEntities.findById(id).map(e -> e.getCurrency());
    }

    /** Whether the item exists in the current company, and whether it is switched on. Empty = no such item. */
    public Optional<Boolean> designationActive(UUID id) {
        return active(designations, id);
    }

    public Optional<Boolean> departmentActive(UUID id) {
        return active(departments, id);
    }

    /** The employee who leads this department, if one is set. */
    public Optional<UUID> departmentHead(UUID id) {
        return departments.findById(id).map(d -> d.getHeadEmployeeId());
    }

    public Optional<Boolean> gradeActive(UUID id) {
        return active(grades, id);
    }

    public Optional<Boolean> categoryActive(UUID id) {
        return active(categories, id);
    }

    public Optional<Boolean> employmentTypeActive(UUID id) {
        return active(employmentTypes, id);
    }

    /** An entry found by its name: its id, its name as written, and whether it is switched on. */
    public record Entry(UUID id, String name, boolean active) {
    }

    /** Every entry of the current company by its name (lower case, trimmed), for matching names typed in a file. */
    public Map<String, Entry> designationsByName() {
        return byName(designations);
    }

    public Map<String, Entry> departmentsByName() {
        return byName(departments);
    }

    public Map<String, Entry> legalEntitiesByName() {
        return byName(legalEntities);
    }

    public Map<String, Entry> branchesByName() {
        return byName(locations);
    }

    public Map<String, Entry> gradesByName() {
        return byName(grades);
    }

    public Map<String, Entry> categoriesByName() {
        return byName(categories);
    }

    public Map<String, Entry> employmentTypesByName() {
        return byName(employmentTypes);
    }

    public Map<UUID, String> designationNames(Collection<UUID> ids) {
        return names(designations, ids);
    }

    public Map<UUID, String> departmentNames(Collection<UUID> ids) {
        return names(departments, ids);
    }

    public Map<UUID, String> branchNames(Collection<UUID> ids) {
        return names(locations, ids);
    }

    public Map<UUID, String> legalEntityNames(Collection<UUID> ids) {
        return names(legalEntities, ids);
    }

    public Map<UUID, String> gradeNames(Collection<UUID> ids) {
        return names(grades, ids);
    }

    public Map<UUID, String> categoryNames(Collection<UUID> ids) {
        return names(categories, ids);
    }

    public Map<UUID, String> employmentTypeNames(Collection<UUID> ids) {
        return names(employmentTypes, ids);
    }

    private static <T extends OrganizationRecord> Map<String, Entry> byName(JpaRepository<T, UUID> repository) {
        var out = new HashMap<String, Entry>();
        repository.findAll().forEach(item -> out.putIfAbsent(item.getName().strip().toLowerCase(java.util.Locale.ROOT),
                new Entry(item.getId(), item.getName(), item.isActive())));
        return out;
    }

    private static <T extends OrganizationRecord> Optional<Boolean> active(JpaRepository<T, UUID> repository, UUID id) {
        return id == null ? Optional.empty() : repository.findById(id).map(OrganizationRecord::isActive);
    }

    private static <T extends OrganizationRecord> Map<UUID, String> names(JpaRepository<T, UUID> repository,
            Collection<UUID> ids) {
        var wanted = ids.stream().filter(id -> id != null).distinct().toList();
        var out = new HashMap<UUID, String>();
        if (!wanted.isEmpty()) {
            repository.findAllById(wanted).forEach(item -> out.put(item.getId(), item.getName()));
        }
        return out;
    }
}
