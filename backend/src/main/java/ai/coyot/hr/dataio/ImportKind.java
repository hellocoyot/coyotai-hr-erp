package ai.coyot.hr.dataio;

import ai.coyot.hr.tenancy.application.Permission;
import java.util.List;
import java.util.Map;

/**
 * One thing that can be imported from Excel. A module registers one as a Spring bean. The engine reads the file,
 * checks required fields and lengths, and calls {@link #check} for the rules of this kind; only when no row has
 * an error does it call {@link #apply}, all in one transaction.
 */
public interface ImportKind {

    /** A column of the template. {@code name} is the header people see and must keep. */
    record Column(String name, boolean required, int maxLength, String hint) {
    }

    /** One row of the file. {@code number} is its row in the sheet (the header is row 1). */
    record Row(int number, Map<String, String> values) {
        public String get(String column) {
            return values.getOrDefault(column, "");
        }
    }

    /** A problem (blocks the import) or a note (the row is skipped, the rest goes on). */
    record Issue(int row, String column, String code, boolean note) {
    }

    record Result(int added, int skipped) {
    }

    /** For example {@code departments}. */
    String code();

    /** What people see, for example "Departments". */
    String label();

    Permission permission();

    /** The module this belongs to: it is gone while that module is off. {@code null}: always there. */
    default String module() {
        return null;
    }

    List<Column> columns();

    /** An example row for the template's notes sheet. */
    Map<String, String> example();

    /** The rules of this kind. Report with {@link Issues#error} or {@link Issues#note}. Rows already have the basics checked. */
    void check(List<Row> rows, Issues issues);

    /** Saves every row that has no note. Throw to undo everything. */
    Result apply(List<Row> rows, List<Issue> notes);

    /** Where a kind reports what it found. */
    final class Issues {
        private final List<Issue> found;

        Issues(List<Issue> found) {
            this.found = found;
        }

        public void error(int row, String column, String code) {
            found.add(new Issue(row, column, code, false));
        }

        public void note(int row, String column, String code) {
            found.add(new Issue(row, column, code, true));
        }
    }
}
