package ai.coyot.hr.organization.application;

import ai.coyot.hr.organization.domain.OrganizationRecord;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import java.time.Clock;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/** The rules all structure records share: permissions, one company, no silent overwrites. */
@Component
class Records {

    private final TransactionTemplate transaction;
    private final Clock clock;

    Records(TransactionTemplate transaction, Clock clock) {
        this.transaction = transaction;
        this.clock = clock;
    }

    <E extends OrganizationRecord, V> Paged<V> page(JpaRepository<E, UUID> repository, Sort sort, int page, int size,
            Function<List<E>, List<V>> view) {
        TenantContext.require(Permission.ORGANIZATION_VIEW);
        return transaction.execute(tx -> {
            var found = repository.findAll(PageRequest.of(page, size, sort.and(Sort.by("id"))));
            return new Paged<>(view.apply(found.getContent()), found.getTotalElements());
        });
    }

    /** Another company's record is simply not found. */
    <E> E find(JpaRepository<E, UUID> repository, UUID id) {
        return repository.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    /** Creates when {@code id} is null, otherwise changes the record the user was looking at. */
    <E extends OrganizationRecord> UUID save(JpaRepository<E, UUID> repository, UUID id, Long version,
            java.util.function.Supplier<E> create, java.util.function.Consumer<E> fill,
            java.util.function.Consumer<E> afterSave) {
        var scope = TenantContext.require(Permission.ORGANIZATION_EDIT);
        try {
            return transaction.execute(tx -> {
                var record = id == null ? create.get() : find(repository, id);
                if (id != null && !record.getVersion().equals(version)) {
                    throw new OrganizationException("record.changed");
                }
                fill.accept(record);
                record.touch(scope.userId(), clock.instant());
                var saved = repository.saveAndFlush(record);
                afterSave.accept(saved);
                return saved.getId();
            });
        } catch (DataIntegrityViolationException e) {
            // Lengths and required fields are checked earlier, so this is the unique name.
            throw new OrganizationException("name.taken");
        }
    }

    <E extends OrganizationRecord> void setActive(JpaRepository<E, UUID> repository, UUID id, boolean active) {
        var scope = TenantContext.require(Permission.ORGANIZATION_EDIT);
        transaction.executeWithoutResult(tx -> {
            var record = find(repository, id);
            record.setActive(active);
            record.touch(scope.userId(), clock.instant());
        });
    }

    static <E extends OrganizationRecord> Comparator<E> byName() {
        return Comparator.comparing(record -> record.getName().toLowerCase());
    }
}
