package ai.coyot.hr.organization.application;

import ai.coyot.hr.organization.domain.Designation;
import ai.coyot.hr.organization.domain.EmployeeCategory;
import ai.coyot.hr.organization.domain.EmploymentType;
import ai.coyot.hr.organization.domain.Grade;
import ai.coyot.hr.organization.domain.ListItem;
import ai.coyot.hr.organization.infrastructure.DesignationRepository;
import ai.coyot.hr.organization.infrastructure.EmployeeCategoryRepository;
import ai.coyot.hr.organization.infrastructure.EmploymentTypeRepository;
import ai.coyot.hr.organization.infrastructure.GradeRepository;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Service;

/** Job titles, grades, employee categories and employment types behave the same way. */
@Service
public class ListService {

    @Schema(name = "ListItemView")
    public record View(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long version,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean active,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int sortOrder) {
    }

    private record Kind<E extends ListItem>(JpaRepository<E, UUID> repository, Supplier<E> create) {
    }

    private final DesignationRepository designations;
    private final GradeRepository grades;
    private final EmployeeCategoryRepository categories;
    private final EmploymentTypeRepository types;
    private final Records records;

    ListService(DesignationRepository designations, GradeRepository grades, EmployeeCategoryRepository categories,
            EmploymentTypeRepository types, Records records) {
        this.designations = designations;
        this.grades = grades;
        this.categories = categories;
        this.types = types;
        this.records = records;
    }

    private Kind<?> kind(ListKind kind) {
        return switch (kind) {
            case designations -> new Kind<>(designations, Designation::new);
            case grades -> new Kind<>(grades, Grade::new);
            case employee_categories -> new Kind<>(categories, EmployeeCategory::new);
            case employment_types -> new Kind<>(types, EmploymentType::new);
        };
    }

    public Paged<View> list(ListKind kind, int page, int size) {
        // Only grades form a ladder; the other lists are alphabetical.
        var byName = Sort.by(Sort.Order.asc("name").ignoreCase());
        var sort = kind == ListKind.grades ? Sort.by(Sort.Order.asc("sortOrder")).and(byName) : byName;
        return list(kind(kind), sort, page, size);
    }

    private <E extends ListItem> Paged<View> list(Kind<E> kind, Sort sort, int page, int size) {
        return records.page(kind.repository(), sort, page, size, found -> found.stream()
                .map(i -> new View(i.getId(), i.getVersion(), i.isActive(), i.getName(), i.getSortOrder()))
                .toList());
    }

    public UUID save(ListKind kind, UUID id, Long version, String name, int sortOrder) {
        return save(kind(kind), id, version, name, sortOrder);
    }

    private <E extends ListItem> UUID save(Kind<E> kind, UUID id, Long version, String name, int sortOrder) {
        return records.save(kind.repository(), id, version, kind.create(), item -> {
            item.setName(name);
            item.setSortOrder(sortOrder);
        }, saved -> {
        });
    }

    public void setActive(ListKind kind, UUID id, boolean active) {
        setActive(kind(kind), id, active);
    }

    private <E extends ListItem> void setActive(Kind<E> kind, UUID id, boolean active) {
        records.setActive(kind.repository(), id, active);
    }
}
