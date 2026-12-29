package ai.coyot.hr.attendance.application;

import ai.coyot.hr.attendance.application.DayCalculator.Entry;
import ai.coyot.hr.attendance.application.WorkCalendar.Kind;
import ai.coyot.hr.attendance.application.WorkCalendar.ShiftRules;
import ai.coyot.hr.attendance.application.WorkCalendar.WorkDay;
import ai.coyot.hr.attendance.domain.ExtraShift;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Days with extra work (docs/specs/working-time-plan.md, R4, and 2.6c-planned-extra-work.md), as plain arithmetic with no
 * database. Planned overtime and work on a day off are slots like an extra shift, with two differences: nobody comes "early
 * for" them, since only the planned time counts; and on a day off nothing of the plan goes to the person's usual hours. A day is then a row
 * of {@link Slot}s: the person's own shift and their extra shifts, by start. The punches are shared out among them, so no
 * minute counts twice, also when somebody stays in from one shift into the next without punching.
 *
 * <p>Someone who stays in changes shift when the first shift ends, or when the next one starts if that is later; the
 * person's own shift always keeps its full length. Coming up to {@link #EARLY} before a shift is coming early for it, not
 * work in the shift before.
 */
final class Duty {

    /** How long before a shift starts somebody may come for it; also the longest gap between two shifts in a row. */
    static final Duration EARLY = PunchDays.BEFORE_SHIFT;

    /** Two shifts may overlap this long, for handing over. */
    static final Duration MOST_OVERLAP = Duration.ofHours(2);

    /** A pause shorter than this does not end a duty. */
    static final Duration REST = Duration.ofHours(2);

    /** One shift on the clock; {@code extraId} and {@code kind} are null for the person's own shift. */
    record Slot(LocalDate day, UUID extraId, LocalDateTime start, LocalDateTime end, ExtraShift.Kind kind) {

        boolean own() {
            return extraId == null;
        }

        boolean overtime() {
            return kind == ExtraShift.Kind.OVERTIME;
        }

        /** Overtime or work on a day off: only the planned time counts. */
        boolean planned() {
            return overtime() || kind == ExtraShift.Kind.DAY_OFF;
        }

        boolean overlaps(Slot other) {
            return start.isBefore(other.end) && end.isAfter(other.start);
        }

        /** How long before {@code next} a first punch-in is meant for that one; half of this shift when it is short. */
        private Duration earlyFor() {
            var half = Duration.between(start, end).dividedBy(2);
            return half.compareTo(EARLY) < 0 ? half : EARLY;
        }
    }

    /** Punched in and out; {@code out} is null while there is no punch-out. */
    record Session(LocalDateTime in, LocalDateTime out) {
    }

    /**
     * What one shift gets of the day. {@code stayedIn}: the person came straight from the shift before; {@code stayedOn}:
     * they went straight on to the next one. No punch was made at those moments.
     */
    record Share(List<Entry> entries, boolean stayedIn, boolean stayedOn) {

        LocalDateTime firstIn() {
            return entries.stream().filter(Entry::in).map(Entry::at).findFirst().orElse(null);
        }

        LocalDateTime lastOut() {
            return entries.isEmpty() || entries.getLast().in() ? null : entries.getLast().at();
        }

        /** From the first in to the last out, in minutes; 0 when that is not known. */
        int gross() {
            return firstIn() == null || lastOut() == null ? 0 : (int) Duration.between(firstIn(), lastOut()).toMinutes();
        }

        private boolean unfinished() {
            return !entries.isEmpty() && (firstIn() == null || lastOut() == null);
        }
    }

    private static final Share NOTHING = new Share(List.of(), false, false);

    /** The person's own share (key null) and that of each extra shift that was worked. */
    record Shares(Map<UUID, Share> byShift) {

        Share own() {
            return byShift.getOrDefault(null, NOTHING);
        }

        Share of(UUID extraId) {
            return byShift.getOrDefault(extraId, NOTHING);
        }
    }

    private Duty() {
    }

    // ----- the shifts on the clock -----

    static Slot slot(LocalDate day, UUID extraId, ShiftRules shift) {
        return new Slot(day, extraId, day.atTime(shift.startTime()),
                (shift.crossesMidnight() ? day.plusDays(1) : day).atTime(shift.endTime()), extraId == null ? null : ExtraShift.Kind.EXTRA_SHIFT);
    }

    static Slot slot(LocalDate day, WorkCalendar.Extra extra) {
        return extra.start() == null ? slot(day, extra.id(), extra.shift()) : new Slot(day, extra.id(), extra.start(), extra.end(), extra.kind());
    }

    /** The extra work of a day, by start. */
    static List<Slot> extras(WorkDay day) {
        return day.extras().stream().map(e -> slot(day.date(), e)).sorted(Comparator.comparing(Slot::start)).toList();
    }

    /** The shifts somebody is expected in: their own on a working day, and the extra ones. */
    static List<Slot> expected(WorkDay day) {
        var all = new ArrayList<>(extras(day));
        if (day.kind() == Kind.WORKING && day.shift() != null && !day.shift().flexible()) {
            all.add(slot(day.date(), null, day.shift()));
        }
        all.sort(Comparator.comparing(Slot::start));
        return all;
    }

    static boolean overlapsTooLong(Slot a, Slot b) {
        var from = a.start().isAfter(b.start()) ? a.start() : b.start();
        var to = a.end().isBefore(b.end()) ? a.end() : b.end();
        return Duration.between(from, to).compareTo(MOST_OVERLAP) > 0;
    }

    /** The last shift of a list, by its end. */
    static Slot last(List<Slot> slots) {
        return slots.stream().max(Comparator.comparing(Slot::end)).orElse(null);
    }

    /** The next day's first shift when it follows in a row on this day's last one, and one of the two days has an extra shift; else null. */
    static Slot following(WorkDay day, WorkDay next) {
        if (day == null || next == null || day.extras().isEmpty() && next.extras().isEmpty()) {
            return null;
        }
        var before = last(expected(day));
        var after = expected(next);
        return before == null || after.isEmpty() || after.getFirst().start().isAfter(before.end().plus(EARLY))
                || !after.getFirst().start().isAfter(before.start()) ? null : after.getFirst();
    }

    /** When somebody who stays in goes from one shift to the next. */
    static LocalDateTime change(Slot a, Slot b) {
        if (b.own() && !a.own()) {
            return b.start().isBefore(a.end()) ? b.start() : a.end();
        }
        return a.end().isAfter(b.start()) ? a.end() : b.start();
    }

    /** After this moment a punch-out shows that the person also worked the following shift. */
    static LocalDateTime workedOn(Slot following) {
        return following.start().plus(following.earlyFor());
    }

    // ----- sharing out the punches -----

    /**
     * @param entries the day's punches, oldest first, with a made-up one where the person stayed in from the day before or
     *     into the next day
     * @param least an extra shift, or overtime inside its planned time, with fewer minutes than this was not worked: the
     *     time stays with the shift beside it
     */
    static Shares share(WorkDay day, List<Entry> entries, int least) {
        var sessions = sessions(entries);
        var slots = slots(day, sessions);
        while (true) {
            var shares = share(slots, sessions);
            var dayOff = day.kind() != Kind.WORKING;
            var alone = slots.size() < 2;
            var tooShort = slots.stream().filter(s -> s.planned() || !alone && (!s.own() || dayOff)).filter(s -> {
                var share = shares.of(s.extraId());
                if (share.entries().isEmpty() || share.unfinished()) {
                    return false;
                }
                return s.planned() ? inside(share.entries(), s.start(), s.end()) < (s.overtime() ? Math.max(1, least) : 1)
                        : share.gross() < Math.max(1, least);
            }).findFirst().orElse(null);
            if (tooShort == null) {
                return shares;
            }
            slots = slots.stream().filter(s -> s != tooShort).toList();
            if (slots.isEmpty()) { // nobody came at the planned time: whatever was worked is just the day's
                var all = new Part();
                sessions.forEach(all::add);
                var own = new HashMap<UUID, Share>();
                own.put(null, new Share(List.copyOf(all.entries), false, false));
                return new Shares(own);
            }
        }
    }

    private static List<Slot> slots(WorkDay day, List<Session> sessions) {
        var extras = extras(day);
        var all = new ArrayList<>(extras);
        var fixed = day.shift() != null && !day.shift().flexible();
        var own = fixed ? slot(day.date(), null, day.shift()) : null;
        var clash = own != null && extras.stream().anyMatch(e -> e.planned() ? own.overlaps(e) : overlapsTooLong(own, e));
        if (own != null && !clash) {
            all.add(own);
        } else if (day.kind() == Kind.WORKING || !fixed) {
            var free = freeHours(day, extras, sessions);
            if (free != null) {
                all.add(free);
            }
        } // a day off on which the extra shift is at the hours of the person's own shift: all of it is the extra shift
        all.sort(Comparator.comparing(Slot::start));
        return all;
    }

    /** Own work without fixed hours: before the extra shift when the person came well before it, else after it. */
    private static Slot freeHours(WorkDay day, List<Slot> extras, List<Session> sessions) {
        var first = extras.getFirst();
        var last = last(extras);
        var came = sessions.stream().map(Session::in).filter(java.util.Objects::nonNull).findFirst().orElse(null);
        if (day.kind() == Kind.WORKING && extras.stream().allMatch(Slot::overtime)) {
            // Beside overtime every other hour is the person's own work: the side of the plan with more of it.
            var all = sessions.stream().filter(s -> s.in() != null && s.out() != null)
                    .flatMap(s -> java.util.stream.Stream.of(new Entry(true, s.in()), new Entry(false, s.out()))).toList();
            var before = came == null ? 0 : inside(all, came, first.start());
            var after = inside(all, last.end(), last.end().plusDays(1));
            return before > 0 && before >= after ? new Slot(day.date(), null, came, first.start(), null)
                    : new Slot(day.date(), null, last.end(), last.end().plusDays(1), null);
        }
        if (came != null && came.isBefore(first.start().minus(EARLY))) {
            // Who went out and came back shortly before the extra shift came back for it: the pause is not work.
            var end = first.start();
            for (var i = 1; i < sessions.size(); i++) {
                var in = sessions.get(i).in();
                if (!in.isBefore(first.start().minus(EARLY)) && in.isBefore(first.start())) {
                    end = sessions.get(i - 1).out();
                    break;
                }
            }
            return new Slot(day.date(), null, came, end, null);
        }
        var cameBack = sessions.stream().anyMatch(s -> s.in() != null && !s.in().isBefore(last.end()));
        return cameBack || day.kind() == Kind.WORKING && day.shift() != null
                ? new Slot(day.date(), null, last.end(), last.end().plusDays(1), null) : null;
    }

    /** The minutes somebody was in between two moments: the time between a punch-out and the next punch-in is not work. */
    static int inside(List<Entry> entries, LocalDateTime start, LocalDateTime end) {
        var total = Duration.ZERO;
        LocalDateTime in = null;
        for (var e : entries) {
            if (e.in()) {
                in = in == null ? e.at() : in;
            } else if (in != null) {
                var from = in.isBefore(start) ? start : in;
                var to = e.at().isAfter(end) ? end : e.at();
                total = to.isAfter(from) ? total.plus(Duration.between(from, to)) : total;
                in = null;
            }
        }
        return (int) total.toMinutes();
    }

    /** First in, last out: a second punch-in changes nothing, and a punch-out without a punch-in belongs to the time before it. */
    static List<Session> sessions(List<Entry> entries) {
        var out = new ArrayList<Session>();
        for (var e : entries) {
            var last = out.isEmpty() ? null : out.getLast();
            var in = last != null && last.out() == null;
            if (e.in()) {
                if (!in) {
                    out.add(new Session(e.at(), null));
                }
            } else if (last == null) {
                out.add(new Session(null, e.at()));
            } else {
                out.set(out.size() - 1, new Session(last.in(), e.at()));
            }
        }
        return out;
    }

    private static final class Part {
        private final List<Entry> entries = new ArrayList<>();
        private boolean stayedIn;
        private boolean stayedOn;

        private void add(Session s) {
            if (s.in() != null) {
                entries.add(new Entry(true, s.in()));
            }
            if (s.out() != null) {
                entries.add(new Entry(false, s.out()));
            }
        }
    }

    private static Shares share(List<Slot> slots, List<Session> sessions) {
        var out = new HashMap<UUID, Share>();
        var left = new ArrayList<>(sessions);
        var stayedIn = false;
        for (var i = 0; i < slots.size(); i++) {
            var a = slots.get(i);
            var b = i + 1 < slots.size() ? slots.get(i + 1) : null;
            var mine = new Part();
            mine.stayedIn = stayedIn;
            stayedIn = false;
            var rest = new ArrayList<Session>();
            for (var s : left) {
                if (b == null) {
                    mine.add(s);
                    continue;
                }
                var in = s.in() == null ? s.out() : s.in();
                var early = !in.isBefore(b.start().minus(a.earlyFor()));
                var intoNext = s.out() == null || s.out().isAfter(b.start());
                if (!rest.isEmpty() || !in.isBefore(a.end()) && (intoNext || early || b.own() && !a.own())
                        || mine.entries.isEmpty() && early && intoNext && !a.planned() && !b.planned()) {
                    rest.add(s);
                    continue;
                }
                var change = change(a, b);
                if (s.in() == null || s.out() == null || !intoNext || !s.out().isAfter(change)) {
                    mine.add(s);
                } else if (!in.isBefore(change)) {
                    rest.add(s);
                } else {
                    mine.add(new Session(s.in(), change));
                    mine.stayedOn = true;
                    rest.add(new Session(change, s.out()));
                    stayedIn = true;
                }
            }
            out.put(a.extraId(), new Share(List.copyOf(mine.entries), mine.stayedIn, mine.stayedOn));
            left = rest;
        }
        return new Shares(out);
    }

    // ----- how long a duty was (R2) -----

    /** A stretch of presence and the business day it counts for. */
    record Presence(LocalDate day, LocalDateTime in, LocalDateTime out) {
    }

    /** The longest duty that began on each day, in minutes from in to out. A pause shorter than {@link #REST} does not end it. */
    static Map<LocalDate, Integer> longest(List<Presence> oldestFirst) {
        var out = new HashMap<LocalDate, Integer>();
        LocalDate day = null;
        LocalDateTime from = null;
        LocalDateTime to = null;
        for (var p : oldestFirst) {
            if (to == null || Duration.between(to, p.in()).compareTo(REST) >= 0) {
                day = p.day();
                from = p.in();
                to = p.out();
            } else if (p.out().isAfter(to)) {
                to = p.out();
            }
            out.merge(day, (int) Duration.between(from, to).toMinutes(), Math::max);
        }
        return out;
    }
}
