package ai.coyot.hr.tenancy.api;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Which modules each server path needs. The whole list is in docs/specs/0.9-module-switches.md; every new path must be
 * added here (a test fails otherwise). The longest matching line decides.
 */
final class ModulePaths {

    /** What a path needs: from every group, at least one module that is on. No groups: always open. */
    record Need(List<Set<String>> groups) {

        boolean metBy(Set<String> on) {
            return groups.stream().allMatch(group -> group.stream().anyMatch(on::contains));
        }
    }

    private static final Need ALWAYS = new Need(List.of());

    private static final Map<String, Need> NEEDS = Map.ofEntries(
            // Always on: sign-in, company setup, users and roles, approvals, messages, employees.
            Map.entry("/api/v1/auth", ALWAYS),
            Map.entry("/api/v1/companies", ALWAYS),
            Map.entry("/api/v1/company", ALWAYS),
            Map.entry("/api/v1/system", ALWAYS),
            Map.entry("/api/v1/organization", ALWAYS),
            Map.entry("/api/v1/imports", ALWAYS),
            Map.entry("/api/v1/access", ALWAYS),
            Map.entry("/api/v1/audit", ALWAYS),
            Map.entry("/api/v1/approvals", ALWAYS),
            Map.entry("/api/v1/notifications", ALWAYS),
            Map.entry("/api/v1/employees", ALWAYS),
            Map.entry("/api/v1/custom-fields", ALWAYS),
            Map.entry("/api/platform", ALWAYS),

            Map.entry("/api/v1/dashboard", all("dashboard")),
            Map.entry("/api/v1/dashboard/attendance", all("dashboard", "attendance")),
            Map.entry("/api/v1/dashboard/leave", all("dashboard", "leave")),
            Map.entry("/api/v1/reports", all("reports")),

            Map.entry("/api/v1/attendance", all("attendance")),
            Map.entry("/api/v1/punches", all("attendance")),
            Map.entry("/api/v1/punch-rules", all("attendance")),
            Map.entry("/api/v1/punch-exemptions", all("attendance")),
            Map.entry("/api/v1/shifts", all("attendance")),
            Map.entry("/api/v1/employees/{}/shifts", all("attendance")),
            Map.entry("/api/v1/employees/{}/working-time", all("attendance")),
            Map.entry("/api/v1/me/punches", all("attendance")), // punching works without self-service
            Map.entry("/api/v1/me/attendance", all("attendance", "self_service")),
            Map.entry("/api/v1/me/attendance/extra-work", all("attendance")), // answering a request works without it too
            Map.entry("/api/v1/me/corrections", all("attendance", "self_service")),
            Map.entry("/api/v1/holiday-calendars", new Need(List.of(Set.of("attendance", "leave")))),
            Map.entry("/api/v1/me/time",
                    new Need(List.of(Set.of("attendance", "leave"), Set.of("self_service")))),

            Map.entry("/api/v1/me/leave", all("leave", "self_service")),
            Map.entry("/api/v1/leave-requests", all("leave")),
            Map.entry("/api/v1/leave-year-ends", all("leave")),
            Map.entry("/api/v1/leave-calendar", all("leave")),
            Map.entry("/api/v1/employees/{}/optional-holidays", new Need(List.of(Set.of("attendance", "leave")))),
            Map.entry("/api/v1/employees/{}/leave", all("leave")),
            Map.entry("/api/v1/leave-types", all("leave")),
            Map.entry("/api/v1/leave-settings", all("leave")),
            Map.entry("/api/v1/leave-policies", all("leave")),

            Map.entry("/api/v1/document-types", all("documents")),
            Map.entry("/api/v1/employees/{}/documents", all("documents")),
            Map.entry("/api/v1/me/documents", all("documents", "self_service")),
            Map.entry("/api/v1/me/document-types", all("documents", "self_service")),

            Map.entry("/api/v1/letters", all("letters")),
            Map.entry("/api/v1/letter-templates", all("letters")),
            Map.entry("/api/v1/letter-signing", all("letters")),
            Map.entry("/api/v1/employees/{}/letters", all("letters")),
            Map.entry("/api/v1/me/letters", all("letters", "self_service")),

            Map.entry("/api/v1/policies", all("policies")),
            Map.entry("/api/v1/policies/mine", all("policies", "self_service")),

            Map.entry("/api/v1/announcements", all("self_service")),
            Map.entry("/api/v1/me/summary", all("self_service")),
            Map.entry("/api/v1/me/changes", all("self_service")),
            Map.entry("/api/v1/me/change-options", all("self_service")),
            Map.entry("/api/v1/me/photo", all("self_service")));

    private ModulePaths() {
    }

    private static Need all(String... modules) {
        return new Need(java.util.Arrays.stream(modules).map(Set::of).toList());
    }

    /** What a path needs. {@code pattern} is the path as the controller declares it; empty when it is not listed. */
    static Optional<Need> needOf(String pattern) {
        var path = pattern.replaceAll("\\{[^}]*}", "{}");
        while (!path.isEmpty()) {
            var need = NEEDS.get(path);
            if (need != null) {
                return Optional.of(need);
            }
            path = path.substring(0, Math.max(0, path.lastIndexOf('/')));
        }
        return Optional.empty();
    }
}
