package ai.coyot.hr.letters.application;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The fields a letter's wording may use. Salary is not among them (HR types any amount by hand). */
final class LetterFields {

    static final List<String> COMMON = List.of("employee.name", "employee.firstName", "employee.lastName",
            "employee.number", "employee.email", "employee.joiningDate", "employee.employmentType",
            "employee.status", "job.title", "job.department", "job.branch", "job.grade", "job.category",
            "job.manager", "job.probationEnd", "company.name", "company.address", "letter.number", "letter.date",
            "signer.name", "signer.title");

    private LetterFields() {
    }

    /** Every field the kind may use, in the order shown in the editor. */
    static List<String> allowedList(LetterKind kind) {
        var all = new ArrayList<>(COMMON);
        kind.extras().forEach(e -> all.add("extra." + e.key()));
        return all;
    }

    static Set<String> allowed(LetterKind kind) {
        return new LinkedHashSet<>(allowedList(kind));
    }

    /** Made-up values for the template preview. */
    static Map<String, String> sample(LetterKind kind) {
        var values = new LinkedHashMap<String, String>();
        values.put("employee.name", "Asha Varma");
        values.put("employee.firstName", "Asha");
        values.put("employee.lastName", "Varma");
        values.put("employee.number", "EMP-00001");
        values.put("employee.email", "asha.varma@example.test");
        values.put("employee.joiningDate", "1 April 2026");
        values.put("employee.employmentType", "Permanent");
        values.put("employee.status", "Active");
        values.put("job.title", "Staff Nurse");
        values.put("job.department", "Nursing");
        values.put("job.branch", "Main Hospital");
        values.put("job.grade", "Grade 3");
        values.put("job.category", "Clinical");
        values.put("job.manager", "Ravi Menon");
        values.put("job.probationEnd", "30 September 2026");
        values.put("company.name", "Sample Company Pvt Ltd");
        values.put("company.address", "1 Example Road, Sample City");
        values.put("letter.number", "PREVIEW");
        values.put("letter.date", "19 December 2026");
        values.put("signer.name", "A. Nair");
        values.put("signer.title", "HR Manager");
        for (var extra : kind.extras()) {
            values.put("extra." + extra.key(), extra.date() ? "31 March 2027" : "Sample " + extra.key() + " text");
        }
        return values;
    }
}
