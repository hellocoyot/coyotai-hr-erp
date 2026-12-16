package ai.coyot.hr.organization.application;

import ai.coyot.hr.organization.domain.Location;
import ai.coyot.hr.organization.domain.WeeklyOff;
import ai.coyot.hr.organization.infrastructure.LegalEntityRepository;
import ai.coyot.hr.organization.infrastructure.LocationRepository;
import ai.coyot.hr.organization.infrastructure.WeeklyOffRepository;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

@Service
public class LocationService {

    public static final int DEFAULT_RADIUS_M = 100;

    /** dayOfWeek: 1 is Monday, 7 is Sunday. */
    public record Off(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @Min(1) @Max(7) int dayOfWeek,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotEmpty List<@NotNull @Min(1) @Max(5) Integer> weeks,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean halfDay) {
    }

    public record Details(String name, UUID legalEntityId, String address, String timeZone, BigDecimal latitude,
            BigDecimal longitude, Integer radiusM, List<Off> weeklyOffs) {
    }

    @Schema(name = "BranchView")
    public record View(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long version,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean active,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID legalEntityId,
            String address,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String timeZone,
            BigDecimal latitude,
            BigDecimal longitude,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int radiusM,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Off> weeklyOffs) {
    }

    private final LocationRepository locations;
    private final LegalEntityRepository entities;
    private final WeeklyOffRepository weeklyOffs;
    private final Records records;

    LocationService(LocationRepository locations, LegalEntityRepository entities, WeeklyOffRepository weeklyOffs,
            Records records) {
        this.locations = locations;
        this.entities = entities;
        this.weeklyOffs = weeklyOffs;
        this.records = records;
    }

    public Paged<View> list(int page, int size) {
        return records.page(locations, Sort.by(Sort.Order.asc("name").ignoreCase()), page, size, found -> {
            var offs = weeklyOffs.findByLocationIdInOrderByDayOfWeek(found.stream().map(Location::getId).toList())
                    .stream().collect(Collectors.groupingBy(WeeklyOff::getLocationId));
            return found.stream().map(l -> new View(l.getId(), l.getVersion(), l.isActive(), l.getName(),
                    l.getLegalEntityId(), l.getAddress(), l.getTimeZone(), l.getLatitude(), l.getLongitude(),
                    l.getRadiusM(), offs.getOrDefault(l.getId(), List.of()).stream()
                            .map(o -> new Off(o.getDayOfWeek(), o.getWeeks(), o.isHalfDay())).toList()))
                    .toList();
        });
    }

    public UUID save(UUID id, Long version, Details details) {
        TenantContext.require(Permission.ORGANIZATION_EDIT);
        if (!ZoneId.getAvailableZoneIds().contains(details.timeZone())) {
            throw new OrganizationException("timezone.unknown");
        }
        if ((details.latitude() == null) != (details.longitude() == null)) {
            throw new OrganizationException("gps.incomplete");
        }
        var offs = details.weeklyOffs() == null ? List.<Off>of() : details.weeklyOffs();
        if (offs.stream().map(Off::dayOfWeek).distinct().count() != offs.size()) {
            throw new OrganizationException("weeklyoff.duplicate");
        }
        return records.save(locations, id, version, Location::new, location -> {
            records.find(entities, details.legalEntityId());
            location.setName(details.name());
            location.update(details.legalEntityId(), details.address(), details.timeZone(), details.latitude(),
                    details.longitude(), details.radiusM() == null ? DEFAULT_RADIUS_M : details.radiusM());
        }, location -> {
            weeklyOffs.deleteAll(weeklyOffs.findByLocationId(location.getId()));
            weeklyOffs.flush();
            offs.forEach(o -> weeklyOffs.save(
                    new WeeklyOff(location.getId(), o.dayOfWeek(), o.weeks(), o.halfDay())));
        });
    }

    public void setActive(UUID id, boolean active) {
        records.setActive(locations, id, active);
    }
}
