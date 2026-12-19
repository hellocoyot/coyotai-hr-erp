package ai.coyot.hr.notification;

import ai.coyot.hr.config.AppProperties;
import ai.coyot.hr.identity.application.UserDirectory;
import ai.coyot.hr.tenancy.application.CompanyService;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.hibernate.id.uuid.UuidVersion7Strategy;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** The notification engine: sends in-app messages and emails, and manages wording and personal choices. */
@Service
public class Notifications {

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([a-zA-Z][a-zA-Z0-9]*)}");

    @Schema(name = "NotificationView")
    public record View(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String type,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String title,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String body,
            String link,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant createdAt,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean read) {
    }

    @Schema(name = "NotificationPage")
    public record Page(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<View> items,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long total,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long unread) {
    }

    @Schema(name = "NotificationPreference")
    public record Preference(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String type,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String label,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean email,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean inApp) {
    }

    @Schema(name = "NotificationWording")
    public record Wording(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String type,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String label,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<String> placeholders,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String subject,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String body,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String defaultSubject,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String defaultBody,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean customised) {
    }

    private final Map<String, NotificationType> types = new LinkedHashMap<>();
    private final JdbcTemplate jdbc;
    private final NotificationTemplateRepository templates;
    private final TransactionTemplate transaction;
    private final UserDirectory users;
    private final CompanyService company;
    private final ApplicationEventPublisher events;
    private final AppProperties app;
    private final Clock clock;

    Notifications(List<NotificationType> registered, JdbcTemplate jdbc, NotificationTemplateRepository templates,
            TransactionTemplate transaction, UserDirectory users, CompanyService company,
            ApplicationEventPublisher events, AppProperties app, Clock clock) {
        registered.stream().sorted(Comparator.comparing(NotificationType::code))
                .forEach(type -> types.put(type.code(), type));
        if (types.size() != registered.size()) {
            throw new IllegalStateException("Two notification types share a code");
        }
        this.jdbc = jdbc;
        this.templates = templates;
        this.transaction = transaction;
        this.users = users;
        this.company = company;
        this.events = events;
        this.app = app;
        this.clock = clock;
    }

    // ----- sending (called by other modules, inside their transaction) -----

    /** Sends in the current company. Does nothing for someone who is not an active member of it. */
    public void send(Notice notice) {
        var scope = TenantContext.current();
        if (scope.tenantId() == null) {
            throw new IllegalStateException("No active company");
        }
        var type = types.get(notice.type());
        if (type == null) {
            throw new IllegalArgumentException("Unknown notification type " + notice.type());
        }
        var membership = company.membershipIdOf(notice.userId());
        if (membership.isEmpty() || company.activeAmong(List.of(membership.get())).isEmpty()) {
            return;
        }
        var wording = wording(type);
        var params = notice.params() == null ? Map.<String, String>of() : notice.params();
        var subject = render(wording.subject(), params);
        var body = render(wording.body(), params);
        var choice = preference(scope.tenantId(), notice.userId(), type.code());
        if (choice.inApp()) {
            jdbc.update("""
                    insert into notifications (id, tenant_id, user_id, type, title, body, link, created_at)
                    values (?, ?, ?, ?, ?, ?, ?, ?)
                    """, UuidVersion7Strategy.INSTANCE.generateUuid(null), scope.tenantId(), notice.userId(),
                    type.code(), cut(subject, 200), cut(body, 4000), cut(notice.link(), 300),
                    Timestamp.from(clock.instant()));
        }
        if (choice.email()) {
            var person = users.byId(List.of(notice.userId())).get(notice.userId());
            if (person != null) {
                var text = notice.link() == null ? body : body + "\n\n" + app.baseUrl() + notice.link();
                events.publishEvent(new NotificationEmail(person.email(), subject, text));
            }
        }
    }

    /** What a message of this kind says for the current company, before names are filled in. */
    private NotificationType.Wording wording(NotificationType type) {
        var custom = templates.findByType(type.code());
        return custom.map(t -> new NotificationType.Wording(t.getSubject(), t.getBody()))
                .orElse(new NotificationType.Wording(type.defaultSubject(), type.defaultBody()));
    }

    // ----- reading, for the signed-in person -----

    public Page mine(boolean unreadOnly, int page, int size) {
        var scope = signedIn();
        return transaction.execute(tx -> {
            var filter = unreadOnly ? " and read_at is null" : "";
            var total = jdbc.queryForObject("select count(*) from notifications where user_id = ?" + filter,
                    Long.class, scope.userId());
            var unread = jdbc.queryForObject(
                    "select count(*) from notifications where user_id = ? and read_at is null", Long.class,
                    scope.userId());
            var items = jdbc.query("""
                    select id, type, title, body, link, created_at, read_at from notifications
                    where user_id = ?""" + filter + " order by created_at desc, id desc limit ? offset ?",
                    (row, i) -> new View(row.getObject("id", UUID.class), row.getString("type"),
                            row.getString("title"), row.getString("body"), row.getString("link"),
                            row.getTimestamp("created_at").toInstant(), row.getTimestamp("read_at") != null),
                    scope.userId(), size, (long) page * size);
            return new Page(items, total == null ? 0 : total, unread == null ? 0 : unread);
        });
    }

    public long unreadCount() {
        var scope = signedIn();
        return transaction.execute(tx -> jdbc.queryForObject(
                "select count(*) from notifications where user_id = ? and read_at is null", Long.class,
                scope.userId()));
    }

    /** Marks one of the person's own messages as read; anyone else's is simply not found. */
    public boolean markRead(UUID id) {
        var scope = signedIn();
        return transaction.execute(tx -> jdbc.update("""
                update notifications set read_at = coalesce(read_at, ?) where id = ? and user_id = ?
                """, Timestamp.from(clock.instant()), id, scope.userId()) > 0);
    }

    public int markAllRead() {
        var scope = signedIn();
        return transaction.execute(tx -> jdbc.update(
                "update notifications set read_at = ? where user_id = ? and read_at is null",
                Timestamp.from(clock.instant()), scope.userId()));
    }

    // ----- personal choices -----

    public List<Preference> preferences() {
        var scope = signedIn();
        return transaction.execute(tx -> types.values().stream().map(type -> {
            var choice = preference(scope.tenantId(), scope.userId(), type.code());
            return new Preference(type.code(), type.label(), choice.email(), choice.inApp());
        }).toList());
    }

    public void setPreference(String type, boolean email, boolean inApp) {
        var scope = signedIn();
        if (!types.containsKey(type)) {
            throw new NotificationException("type.unknown");
        }
        transaction.executeWithoutResult(tx -> jdbc.update("""
                insert into notification_preferences (id, tenant_id, user_id, type, email, in_app)
                values (?, ?, ?, ?, ?, ?)
                on conflict (tenant_id, user_id, type) do update set email = excluded.email, in_app = excluded.in_app
                """, UuidVersion7Strategy.INSTANCE.generateUuid(null), scope.tenantId(), scope.userId(), type, email,
                inApp));
    }

    private record Choice(boolean email, boolean inApp) {
    }

    private Choice preference(UUID tenant, UUID user, String type) {
        return jdbc.query("select email, in_app from notification_preferences where user_id = ? and type = ?",
                (row, i) -> new Choice(row.getBoolean("email"), row.getBoolean("in_app")), user, type).stream()
                .findFirst().orElse(new Choice(types.get(type) == null || types.get(type).emailByDefault(), true));
    }

    // ----- a company's own wording -----

    public List<Wording> wordings() {
        TenantContext.require(Permission.NOTIFICATIONS_MANAGE);
        return transaction.execute(tx -> types.values().stream().map(type -> {
            var custom = templates.findByType(type.code());
            return new Wording(type.code(), type.label(), type.placeholders(),
                    custom.map(NotificationTemplate::getSubject).orElse(type.defaultSubject()),
                    custom.map(NotificationTemplate::getBody).orElse(type.defaultBody()),
                    type.defaultSubject(), type.defaultBody(), custom.isPresent());
        }).toList());
    }

    public void saveWording(String typeCode, String subject, String body) {
        var scope = TenantContext.require(Permission.NOTIFICATIONS_MANAGE);
        var type = types.get(typeCode);
        if (type == null) {
            throw new NotificationException("type.unknown");
        }
        for (var text : List.of(subject, body)) {
            var found = PLACEHOLDER.matcher(text);
            while (found.find()) {
                if (!type.placeholders().contains(found.group(1))) {
                    throw new NotificationException("placeholder.unknown");
                }
            }
        }
        transaction.executeWithoutResult(tx -> {
            var row = templates.findByType(typeCode).orElseGet(() -> new NotificationTemplate(typeCode));
            row.write(subject.strip(), body.strip(), scope.userId(), clock.instant());
            templates.saveAndFlush(row);
        });
    }

    /** Back to the wording that comes with the product. */
    public void resetWording(String typeCode) {
        TenantContext.require(Permission.NOTIFICATIONS_MANAGE);
        transaction.executeWithoutResult(tx -> templates.findByType(typeCode).ifPresent(templates::delete));
    }

    /** Removes messages older than {@code before}, for the current company. Used by the clean-up job. */
    public int removeOlderThan(Instant before) {
        return transaction.execute(tx -> jdbc.update("delete from notifications where created_at < ?",
                Timestamp.from(before)));
    }

    // ----- helpers -----

    private static String render(String text, Map<String, String> params) {
        var out = new StringBuilder();
        var found = PLACEHOLDER.matcher(text);
        while (found.find()) {
            var value = params.get(found.group(1));
            found.appendReplacement(out, java.util.regex.Matcher.quoteReplacement(value == null ? "" : value));
        }
        found.appendTail(out);
        return out.toString();
    }

    private static String cut(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }

    private static TenantContext.Scope signedIn() {
        var scope = TenantContext.current();
        if (scope.tenantId() == null || scope.userId() == null) {
            throw new org.springframework.security.access.AccessDeniedException("No active company");
        }
        return scope;
    }

    /** For tests and the settings screen: the kinds of message that exist. */
    public List<String> typeCodes() {
        return new ArrayList<>(types.keySet());
    }
}
