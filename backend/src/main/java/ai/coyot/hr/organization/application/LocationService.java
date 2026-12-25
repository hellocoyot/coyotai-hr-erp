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
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashSet;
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

    /**
     * {@code weeklyOffsFrom}: the day a changed weekly-off pattern starts (today when empty). Past months keep the
     * pattern they had.
     */
    public record Details(String name, UUID legalEntityId, String address, String timeZone, BigDecimal latitude,
            BigDecimal longitude, Integer radiusM, List<Off> weeklyOffs, LocalDate weeklyOffsFrom) {
    }

    /** One dated version of a branch's weekly-off pattern. */
    @Schema(name = "WeeklyOffVersion")
    public record OffVersion(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate from,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Off> weeklyOffs) {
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
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Off> weeklyOffs,
            LocalDate weeklyOffsFrom,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<OffVersion> weeklyOffHistory) {
    }

    /** Where the first version of a pattern starts: a branch's pattern from the day it was made has always held. */
    public static final LocalDate ALWAYS = LocalDate.of(1970, 1, 1);

    private final LocationRepository locations;
    private final LegalEntityRepository entities;
    private final WeeklyOffRepository weeklyOffs;
    private final Records records;
    private final Clock clock;
    private final org.springframework.context.ApplicationEventPublisher events;
    private final OrganizationLookup organization;

    LocationService(LocationRepository locations, LegalEntityRepository entities, WeeklyOffRepository weeklyOffs,
            Records records, Clock clock, org.springframework.context.ApplicationEventPublisher events,
            OrganizationLookup organization) {
        this.organization = organization;
        this.events = events;
        this.clock = clock;
        this.locations = locations;
        this.entities = entities;
        this.weeklyOffs = weeklyOffs;
        this.records = records;
    }

    public Paged<View> list(int page, int size) {
        return records.page(locations, Sort.by(Sort.Order.asc("name").ignoreCase()), page, size, found -> {
            var offs = weeklyOffs.findByLocationIdInOrderByDayOfWeek(found.stream().map(Location::getId).toList())
                    .stream().collect(Collectors.groupingBy(WeeklyOff::getLocationId));
            var today = organization.today(clock.instant());
            return found.stream().map(l -> {
                var history = WeeklyOffHistory.of(offs.getOrDefault(l.getId(), List.of()));
                var inForce = history.versions().stream().filter(v -> !v.from().isAfter(today))
                        .reduce((first, second) -> second);
                return new View(l.getId(), l.getVersion(), l.isActive(), l.getName(), l.getLegalEntityId(),
                        l.getAddress(), l.getTimeZone(), l.getLatitude(), l.getLongitude(), l.getRadiusM(),
                        inForce.map(v -> toOffs(v.rules())).orElse(List.of()),
                        inForce.map(v -> v.from()).filter(d -> !d.equals(ALWAYS)).orElse(null),
                        history.versions().stream().map(v -> new OffVersion(v.from(), toOffs(v.rules()))).toList());
            }).toList();
        });
    }

    private static List<Off> toOffs(List<WeeklyOffHistory.Rule> rules) {
        return rules.stream().map(r -> new Off(r.dayOfWeek(), r.weeks(), r.halfDay())).toList();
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
            if (details.weeklyOffs() != null) {
                saveWeeklyOffs(location.getId(), offs, id == null ? ALWAYS : details.weeklyOffsFrom());
            }
        });
    }

    /**
     * A changed pattern becomes a new version from {@code from} (today when empty), so earlier days keep the pattern
     * they had. The pattern of a new branch applies from the beginning. A change with the same start date as an
     * existing version corrects that version. A pattern equal to the one already in force changes nothing.
     */
    private void saveWeeklyOffs(UUID locationId, List<Off> offs, LocalDate requestedFrom) {
        var history = WeeklyOffHistory.of(weeklyOffs.findByLocationId(locationId));
        var from = requestedFrom != null ? requestedFrom : organization.todayAt(locationId, clock.instant());
        if (history.versions().isEmpty() && offs.isEmpty()) {
            return;
        }
        var inForce = history.on(from);
        if (history.versions().stream().noneMatch(v -> v.from().equals(from)) && same(inForce, offs)
                && !history.versions().isEmpty()) {
            return;
        }
        weeklyOffs.deleteAll(weeklyOffs.findByLocationIdAndEffectiveFrom(locationId, from));
        weeklyOffs.flush();
        if (offs.isEmpty()) {
            weeklyOffs.save(new WeeklyOff(locationId, from, 0, List.of(1), false));
        }
        offs.forEach(o -> weeklyOffs.save(new WeeklyOff(locationId, from, o.dayOfWeek(), o.weeks(), o.halfDay())));
        weeklyOffs.flush();
        events.publishEvent(new WeeklyOffsChanged(locationId, from));
    }

    private static boolean same(List<WeeklyOffHistory.Rule> current, List<Off> wanted) {
        return key(current.stream().map(r -> new Off(r.dayOfWeek(), r.weeks(), r.halfDay())).toList())
                .equals(key(wanted));
    }

    private static java.util.Set<String> key(List<Off> offs) {
        var out = new HashSet<String>();
        offs.forEach(o -> out.add(o.dayOfWeek() + ":" + o.weeks().stream().distinct().sorted().toList() + ":" + o.halfDay()));
        return out;
    }

    public void setActive(UUID id, boolean active) {
        records.setActive(locations, id, active);
    }
}
