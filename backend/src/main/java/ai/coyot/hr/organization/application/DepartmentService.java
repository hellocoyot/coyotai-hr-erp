package ai.coyot.hr.organization.application;

import ai.coyot.hr.organization.domain.Department;
import ai.coyot.hr.organization.infrastructure.DepartmentRepository;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class DepartmentService {

    @Schema(name = "DepartmentView")
    public record View(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long version,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean active,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            UUID parentId) {
    }

    private final DepartmentRepository departments;
    private final Records records;
    private final JdbcTemplate jdbc;

    DepartmentService(DepartmentRepository departments, Records records, JdbcTemplate jdbc) {
        this.departments = departments;
        this.records = records;
        this.jdbc = jdbc;
    }

    public Paged<View> list(int page, int size) {
        return records.page(departments, Sort.by(Sort.Order.asc("name").ignoreCase()), page, size,
                found -> found.stream().map(d -> new View(d.getId(), d.getVersion(), d.isActive(), d.getName(),
                        d.getParentId())).toList());
    }

    public UUID save(UUID id, Long version, String name, UUID parentId) {
        return records.save(departments, id, version, Department::new, department -> {
            if (parentId != null) {
                // One move at a time per company, or two moves together could make a loop.
                jdbc.queryForList("select pg_advisory_xact_lock(hashtext(?))",
                        "departments:" + TenantContext.current().tenantId());
                records.find(departments, parentId);
                var parents = departments.findAll().stream().filter(d -> d.getParentId() != null)
                        .collect(Collectors.toMap(Department::getId, Department::getParentId));
                if (id != null && Department.makesLoop(id, parentId, parents)) {
                    throw new OrganizationException("department.loop");
                }
            }
            department.setName(Objects.requireNonNull(name));
            department.setParentId(parentId);
        }, saved -> {
        });
    }

    public void setActive(UUID id, boolean active) {
        records.setActive(departments, id, active);
    }
}
