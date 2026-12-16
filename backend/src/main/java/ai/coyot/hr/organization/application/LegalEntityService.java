package ai.coyot.hr.organization.application;

import ai.coyot.hr.organization.domain.LegalEntity;
import ai.coyot.hr.organization.domain.Registration;
import ai.coyot.hr.organization.infrastructure.LegalEntityRepository;
import ai.coyot.hr.organization.infrastructure.RegistrationRepository;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Currency;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

@Service
public class LegalEntityService {

    public record Details(String name, String countryCode, String currency, int fiscalYearStartMonth, String address,
            String letterhead, Map<String, String> registrations) {
    }

    @Schema(name = "LegalEntityView")
    public record View(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long version,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean active,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String countryCode,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String currency,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int fiscalYearStartMonth,
            String address,
            String letterhead,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Map<String, String> registrations) {
    }

    private final LegalEntityRepository entities;
    private final RegistrationRepository registrations;
    private final ReferenceData reference;
    private final Records records;

    LegalEntityService(LegalEntityRepository entities, RegistrationRepository registrations, ReferenceData reference,
            Records records) {
        this.entities = entities;
        this.registrations = registrations;
        this.reference = reference;
        this.records = records;
    }

    public Paged<View> list(int page, int size) {
        return records.page(entities, Sort.by(Sort.Order.asc("name").ignoreCase()), page, size, found -> {
            var numbers = registrations.findByLegalEntityIdIn(found.stream().map(LegalEntity::getId).toList()).stream()
                    .collect(Collectors.groupingBy(Registration::getLegalEntityId));
            return found.stream().map(e -> new View(e.getId(), e.getVersion(), e.isActive(), e.getName(),
                    e.getCountryCode(), e.getCurrency(), e.getFiscalYearStartMonth(), e.getAddress(), e.getLetterhead(),
                    numbers.getOrDefault(e.getId(), List.of()).stream().collect(Collectors.toMap(
                            Registration::getTypeCode, Registration::getNumber, (a, b) -> a, LinkedHashMap::new))))
                    .toList();
        });
    }

    public UUID save(UUID id, Long version, Details details) {
        TenantContext.require(Permission.ORGANIZATION_EDIT);
        var country = reference.country(details.countryCode())
                .orElseThrow(() -> new OrganizationException("country.unknown"));
        if (Currency.getAvailableCurrencies().stream()
                .noneMatch(c -> c.getCurrencyCode().equals(details.currency()))) {
            throw new OrganizationException("currency.unknown");
        }
        var allowed = reference.registrationTypes(country.code()).stream()
                .map(ReferenceData.RegistrationType::code).collect(Collectors.toSet());
        var numbers = details.registrations() == null ? Map.<String, String>of() : details.registrations();
        numbers.forEach((type, number) -> {
            if (!allowed.contains(type) || (number != null && number.strip().length() > 50)) {
                throw new OrganizationException("registration.invalid");
            }
        });
        return records.save(entities, id, version, LegalEntity::new, entity -> {
            entity.setName(details.name());
            entity.update(country.code(), details.currency(), details.fiscalYearStartMonth(), "en",
                    details.address(), details.letterhead());
        }, entity -> {
            registrations.deleteAll(registrations.findByLegalEntityId(entity.getId()));
            registrations.flush();
            numbers.forEach((type, number) -> {
                if (number != null && !number.isBlank()) {
                    registrations.save(new Registration(entity.getId(), type, number.strip()));
                }
            });
        });
    }

    public void setActive(UUID id, boolean active) {
        records.setActive(entities, id, active);
    }
}
