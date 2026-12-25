package ai.coyot.hr.organization.application;

import ai.coyot.hr.organization.domain.WeeklyOff;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.TreeMap;

/**
 * A branch's weekly-off pattern over time. The pattern in force on a day is the version with the latest start date up
 * to that day; before the first version there are no weekly offs.
 */
public final class WeeklyOffHistory {

    /** A day of the week (1 Monday to 7 Sunday), in which weeks of the month (1 to 5), whole or half. */
    public record Rule(int dayOfWeek, List<Integer> weeks, boolean halfDay) {
    }

    /** The pattern that starts on {@code from}. */
    public record Version(LocalDate from, List<Rule> rules) {
    }

    public static final WeeklyOffHistory NONE = new WeeklyOffHistory(List.of());

    private final List<Version> versions;

    WeeklyOffHistory(List<Version> versions) {
        this.versions = versions.stream().sorted(Comparator.comparing(Version::from)).toList();
    }

    static WeeklyOffHistory of(List<WeeklyOff> rows) {
        var byDate = new TreeMap<LocalDate, List<Rule>>();
        for (var row : rows) {
            var rules = byDate.computeIfAbsent(row.getEffectiveFrom(), d -> new ArrayList<>());
            if (!row.isNoneMarker()) {
                rules.add(new Rule(row.getDayOfWeek(), row.getWeeks(), row.isHalfDay()));
            }
        }
        var out = new ArrayList<Version>();
        byDate.forEach((from, rules) -> out.add(new Version(from,
                rules.stream().sorted(Comparator.comparingInt(Rule::dayOfWeek)).toList())));
        return new WeeklyOffHistory(out);
    }

    public List<Version> versions() {
        return versions;
    }

    /** The rules in force on {@code day}. */
    public List<Rule> on(LocalDate day) {
        List<Rule> found = List.of();
        for (var version : versions) {
            if (version.from().isAfter(day)) {
                break;
            }
            found = version.rules();
        }
        return found;
    }

    /** The week of the month a day falls in: days 1 to 7 are week 1, and so on (the 1st to 5th Saturday). */
    public static int weekOfMonth(LocalDate day) {
        return (day.getDayOfMonth() - 1) / 7 + 1;
    }

    /** The rule that makes {@code day} a weekly off, if any (a whole-day rule wins over a half-day one). */
    public java.util.Optional<Rule> ruleFor(LocalDate day) {
        return ruleFor(on(day), day);
    }

    /** The same for a given pattern, for example a person's own. */
    public static java.util.Optional<Rule> ruleFor(List<Rule> rules, LocalDate day) {
        var week = weekOfMonth(day);
        return rules.stream()
                .filter(r -> r.dayOfWeek() == day.getDayOfWeek().getValue() && r.weeks().contains(week))
                .min(Comparator.comparing(Rule::halfDay));
    }
}
