package ai.coyot.hr;

import static org.assertj.core.api.Assertions.assertThat;

import ai.coyot.hr.employee.domain.DocumentType;
import ai.coyot.hr.employee.domain.PersonDocument;
import java.lang.reflect.Method;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Known-answer tests for the document rules: which reminder is due on which day, and which documents count as
 * present for a mandatory type. The rules class is package-private in the employee module, so it is reached by
 * reflection to keep the module's internals closed.
 */
class DocumentRulesTest {

    static final LocalDate TODAY = LocalDate.of(2026, 12, 19);
    static final Class<?> RULES = load();

    static Class<?> load() {
        try {
            return Class.forName("ai.coyot.hr.employee.application.DocumentRules");
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }

    static Object call(String name, Class<?>[] types, Object... args) throws Exception {
        Method method = RULES.getDeclaredMethod(name, types);
        method.setAccessible(true);
        return method.invoke(null, args);
    }

    static int due(LocalDate expiry) throws Exception {
        return (int) call("dueMilestone", new Class<?>[] {LocalDate.class, LocalDate.class}, expiry, TODAY);
    }

    @Test
    void theMostUrgentReachedMilestoneIsDue() throws Exception {
        assertThat(due(TODAY.plusDays(60))).isEqualTo(-1);
        assertThat(due(TODAY.plusDays(31))).isEqualTo(-1);
        assertThat(due(TODAY.plusDays(30))).isEqualTo(30);
        assertThat(due(TODAY.plusDays(29))).isEqualTo(30);
        assertThat(due(TODAY.plusDays(8))).isEqualTo(30);
        assertThat(due(TODAY.plusDays(7))).isEqualTo(7);
        assertThat(due(TODAY.plusDays(1))).isEqualTo(7);
        assertThat(due(TODAY)).isEqualTo(0);
        assertThat(due(TODAY.minusDays(5))).isEqualTo(0); // already past: one expiry reminder
    }

    @Test
    @SuppressWarnings("unchecked")
    void everyMilestoneReachedIsHandledTogether() throws Exception {
        var types = new Class<?>[] {LocalDate.class, LocalDate.class};
        assertThat((List<Integer>) call("reached", types, TODAY.plusDays(40), TODAY)).isEmpty();
        assertThat((List<Integer>) call("reached", types, TODAY.plusDays(20), TODAY)).containsExactly(30);
        assertThat((List<Integer>) call("reached", types, TODAY.plusDays(5), TODAY)).containsExactly(30, 7);
        assertThat((List<Integer>) call("reached", types, TODAY, TODAY)).containsExactly(30, 7, 0);
        assertThat((List<Integer>) call("reached", types, TODAY.minusDays(3), TODAY)).containsExactly(30, 7, 0);
    }

    @Test
    void aDocumentCountsUnlessWithdrawnRejectedOrPastItsExpiryDate() throws Exception {
        var type = UUID.randomUUID();
        assertThat(counts(document(type, PersonDocument.Status.PENDING, true, null))).isTrue();
        assertThat(counts(document(type, PersonDocument.Status.VERIFIED, true, TODAY))).isTrue(); // valid on its last day
        assertThat(counts(document(type, PersonDocument.Status.VERIFIED, true, TODAY.minusDays(1)))).isFalse();
        assertThat(counts(document(type, PersonDocument.Status.REJECTED, true, null))).isFalse();
        assertThat(counts(document(type, PersonDocument.Status.VERIFIED, false, null))).isFalse();
    }

    @Test
    @SuppressWarnings("unchecked")
    void onlyMandatoryActiveTypesWithNoCountingDocumentAreMissing() throws Exception {
        var permanent = UUID.randomUUID();
        var contract = UUID.randomUUID();
        var identity = type("Identity documents", true, 2);
        var address = type("Address proof", true, 3);
        var optional = type("Appointment letters", true, 5);
        var switchedOff = type("Old kind", false, 1);
        var all = Map.of(identity.getId(), identity, address.getId(), address, optional.getId(), optional,
                switchedOff.getId(), switchedOff);
        var mandatory = Map.of(identity.getId(), Set.of(permanent), address.getId(), Set.of(permanent, contract),
                switchedOff.getId(), Set.of(permanent));
        var have = List.of(document(identity.getId(), PersonDocument.Status.PENDING, true, null),
                document(address.getId(), PersonDocument.Status.REJECTED, true, null));
        var missing = (List<DocumentType>) call("missing",
                new Class<?>[] {UUID.class, java.util.Collection.class, Map.class, Map.class, LocalDate.class},
                permanent, have, all, mandatory, TODAY);
        // Identity has a pending document (counts); address proof's only document was rejected; "Old kind" is off.
        assertThat(missing).extracting(DocumentType::getName).containsExactly("Address proof");
        var forContract = (List<DocumentType>) call("missing",
                new Class<?>[] {UUID.class, java.util.Collection.class, Map.class, Map.class, LocalDate.class},
                contract, List.of(), all, mandatory, TODAY);
        assertThat(forContract).extracting(DocumentType::getName).containsExactly("Address proof");
        // A person with no job has nothing mandatory.
        var none = (List<DocumentType>) call("missing",
                new Class<?>[] {UUID.class, java.util.Collection.class, Map.class, Map.class, LocalDate.class},
                null, List.of(), all, mandatory, TODAY);
        assertThat(none).isEmpty();
    }

    private static boolean counts(PersonDocument document) throws Exception {
        return (boolean) call("counts", new Class<?>[] {PersonDocument.class, LocalDate.class}, document, TODAY);
    }

    private static PersonDocument document(UUID type, PersonDocument.Status status, boolean active, LocalDate expiry) {
        var document = new PersonDocument(UUID.randomUUID(), type);
        document.setStatus(status);
        document.setActive(active);
        document.setExpiryDate(expiry);
        return document;
    }

    private static DocumentType type(String name, boolean active, int order) throws Exception {
        var type = new DocumentType();
        type.setName(name);
        type.setActive(active);
        type.setSortOrder(order);
        var id = DocumentType.class.getSuperclass().getDeclaredField("id");
        id.setAccessible(true);
        id.set(type, UUID.randomUUID());
        return type;
    }
}
