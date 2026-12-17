package ai.coyot.hr.audit;

import ai.coyot.hr.tenancy.application.TenantContext;
import jakarta.annotation.PostConstruct;
import jakarta.persistence.EntityManagerFactory;
import java.sql.PreparedStatement;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.engine.spi.SharedSessionContractImplementor;
import org.hibernate.engine.spi.TransactionCompletionCallbacks;
import org.hibernate.event.service.spi.EventListenerRegistry;
import org.hibernate.event.spi.EventType;
import org.hibernate.event.spi.PostDeleteEvent;
import org.hibernate.event.spi.PostDeleteEventListener;
import org.hibernate.event.spi.PostInsertEvent;
import org.hibernate.event.spi.PostInsertEventListener;
import org.hibernate.event.spi.PostUpdateEvent;
import org.hibernate.event.spi.PostUpdateEventListener;
import org.hibernate.persister.entity.EntityPersister;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import tools.jackson.databind.json.JsonMapper;

/**
 * Writes the audit log for every {@link Audited} record, whoever changed it and whichever service did it.
 * The row is written just before the transaction commits, on the same connection, so the change and its
 * record stand or fall together.
 */
@Component
class AuditListener implements PostInsertEventListener, PostUpdateEventListener, PostDeleteEventListener {

    /** Bookkeeping fields: they change on every save and say nothing about the business. */
    private static final Set<String> NOISE = Set.of("tenantId", "version", "createdAt", "createdBy", "updatedAt",
            "updatedBy");

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final EntityManagerFactory factory;
    private final Clock clock;

    AuditListener(EntityManagerFactory factory, Clock clock) {
        this.factory = factory;
        this.clock = clock;
    }

    @PostConstruct
    void register() {
        var registry = factory.unwrap(SessionFactoryImplementor.class).getServiceRegistry()
                .getService(EventListenerRegistry.class);
        registry.appendListeners(EventType.POST_INSERT, this);
        registry.appendListeners(EventType.POST_UPDATE, this);
        registry.appendListeners(EventType.POST_DELETE, this);
    }

    @Override
    public void onPostInsert(PostInsertEvent event) {
        record(event.getSession(), event.getEntity(), event.getPersister(), event.getId(), "CREATE", null,
                event.getState());
    }

    @Override
    public void onPostUpdate(PostUpdateEvent event) {
        record(event.getSession(), event.getEntity(), event.getPersister(), event.getId(), "UPDATE",
                event.getOldState(), event.getState());
    }

    @Override
    public void onPostDelete(PostDeleteEvent event) {
        record(event.getSession(), event.getEntity(), event.getPersister(), event.getId(), "DELETE",
                event.getDeletedState(), null);
    }

    @Override
    public boolean requiresPostCommitHandling(EntityPersister persister) {
        return false;
    }

    private void record(org.hibernate.engine.spi.SharedSessionContractImplementor session, Object entity, EntityPersister persister,
            Object id, String action, Object[] before, Object[] after) {
        var audited = entity.getClass().getAnnotation(Audited.class);
        if (audited == null) {
            return;
        }
        var names = persister.getPropertyNames();
        var hidden = Set.of(audited.hide());
        var changes = new LinkedHashMap<String, Map<String, Object>>();
        UUID tenant = null;
        String label = null;
        for (var i = 0; i < names.length; i++) {
            var name = names[i];
            var from = before == null ? null : before[i];
            var to = after == null ? null : after[i];
            if (name.equals("tenantId")) {
                tenant = (UUID) (to != null ? to : from);
            }
            if (name.equals("name") && (to != null || from != null)) {
                label = String.valueOf(to != null ? to : from);
            }
            if (NOISE.contains(name) || (from == null && to == null)) {
                continue;
            }
            if (action.equals("UPDATE") && java.util.Objects.equals(from, to)) {
                continue;
            }
            if (!isSimple(from) || !isSimple(to)) {
                continue; // collections and nested records are audited as their own records
            }
            var entry = new LinkedHashMap<String, Object>();
            if (hidden.contains(name)) {
                entry.put("hidden", true);
            } else {
                if (!action.equals("CREATE")) {
                    entry.put("from", plain(from));
                }
                if (!action.equals("DELETE")) {
                    entry.put("to", plain(to));
                }
            }
            changes.put(name, entry);
        }
        if (action.equals("UPDATE") && changes.isEmpty()) {
            return;
        }
        var scope = TenantContext.current();
        var company = tenant != null ? tenant : scope.tenantId();
        if (company == null) {
            return;
        }
        var summary = audited.value() + (label == null ? "" : " “" + label + "”");
        var request = RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes web
                ? web.getRequest() : null;
        var row = new Row(company, scope.userId(), action, audited.value(), (UUID) id, summary,
                JSON.writeValueAsString(changes), request == null ? null : request.getRemoteAddr(),
                request == null ? null : cut(request.getHeader("User-Agent"), 300), clock.instant());
        session.getTransactionCompletionCallbacks().registerCallback(
                (TransactionCompletionCallbacks.BeforeCompletionCallback) s -> write(s, row));
    }

    private record Row(UUID tenant, UUID actor, String action, String type, UUID id, String summary, String changes,
            String ip, String agent, java.time.Instant at) {
    }

    private static void write(SharedSessionContractImplementor session, Row row) {
        var connection = session.getJdbcCoordinator().getLogicalConnection().getPhysicalConnection();
        try (PreparedStatement insert = connection.prepareStatement("""
                insert into audit_events (id, tenant_id, at, actor_user_id, actor_email, action, entity_type,
                                          entity_id, summary, changes, ip_address, user_agent)
                values (uuidv7(), ?, ?, ?, (select email from users where id = ?), ?, ?, ?, ?, ?::jsonb, ?, ?)
                """)) {
            insert.setObject(1, row.tenant());
            insert.setTimestamp(2, Timestamp.from(row.at()));
            insert.setObject(3, row.actor());
            insert.setObject(4, row.actor());
            insert.setString(5, row.action());
            insert.setString(6, row.type());
            insert.setObject(7, row.id());
            insert.setString(8, cut(row.summary(), 500));
            insert.setString(9, row.changes());
            insert.setString(10, row.ip());
            insert.setString(11, row.agent());
            insert.executeUpdate();
        } catch (java.sql.SQLException e) {
            throw new IllegalStateException("The audit record could not be written", e);
        }
    }

    private static boolean isSimple(Object value) {
        return value == null || value instanceof CharSequence || value instanceof Number || value instanceof Boolean
                || value instanceof Enum<?> || value instanceof UUID || value instanceof java.time.temporal.TemporalAccessor;
    }

    private static Object plain(Object value) {
        return value == null || value instanceof Number || value instanceof Boolean ? value : value.toString();
    }

    private static String cut(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }
}
