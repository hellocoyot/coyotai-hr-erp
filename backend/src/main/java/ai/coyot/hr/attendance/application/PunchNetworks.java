package ai.coyot.hr.attendance.application;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * The office network list of a branch: internet addresses or ranges, one per line (or separated by commas or spaces),
 * for example {@code 203.0.113.7} or {@code 203.0.113.0/24}. Only written addresses are read; no name is ever looked up.
 */
final class PunchNetworks {

    static final int MOST_ENTRIES = 50;

    private static final Pattern SEPARATORS = Pattern.compile("[\\s,;]+");
    private static final Pattern LITERAL = Pattern.compile("[0-9a-fA-F:.]+");

    record Entry(byte[] address, int bits) {
    }

    private PunchNetworks() {
    }

    /** The list as typed, one entry per line with nothing else; refuses an entry that is not an address or range. */
    static String normalise(String text) {
        var entries = parse(text);
        var out = new StringBuilder();
        for (var token : SEPARATORS.split(text == null ? "" : text.strip())) {
            if (!token.isEmpty()) {
                out.append(out.isEmpty() ? "" : "\n").append(token);
            }
        }
        if (entries.size() > MOST_ENTRIES) {
            throw new AttendanceException("punch.network-many");
        }
        return out.toString();
    }

    static List<Entry> parse(String text) {
        var entries = new ArrayList<Entry>();
        for (var token : SEPARATORS.split(text == null ? "" : text.strip())) {
            if (token.isEmpty()) {
                continue;
            }
            var slash = token.indexOf('/');
            var host = slash < 0 ? token : token.substring(0, slash);
            var address = literal(host);
            var bits = address.length * 8;
            if (slash >= 0) {
                try {
                    bits = Integer.parseInt(token.substring(slash + 1));
                } catch (NumberFormatException e) {
                    throw new AttendanceException("punch.network-invalid");
                }
                if (bits < 0 || bits > address.length * 8) {
                    throw new AttendanceException("punch.network-invalid");
                }
            }
            entries.add(new Entry(address, bits));
        }
        return entries;
    }

    /** Whether a computer at this address may punch. An empty list allows any address. */
    static boolean allows(String list, String address) {
        var entries = parse(list);
        if (entries.isEmpty()) {
            return true;
        }
        byte[] who;
        try {
            who = literal(address == null ? "" : address.strip());
        } catch (AttendanceException e) {
            return false;
        }
        for (var entry : entries) {
            if (entry.address().length == who.length && sameBits(entry.address(), who, entry.bits())) {
                return true;
            }
        }
        return false;
    }

    private static boolean sameBits(byte[] a, byte[] b, int bits) {
        var whole = bits / 8;
        for (var i = 0; i < whole; i++) {
            if (a[i] != b[i]) {
                return false;
            }
        }
        var rest = bits % 8;
        if (rest == 0) {
            return true;
        }
        var mask = (0xFF << (8 - rest)) & 0xFF;
        return (a[whole] & mask) == (b[whole] & mask);
    }

    private static byte[] literal(String host) {
        // Only written addresses are read, never names: an IPv4 address is read here by hand, and an IPv6 address
        // (it has colons, so it cannot be a name) by the JDK, which looks nothing up for it.
        if (host.isEmpty() || !LITERAL.matcher(host).matches()) {
            throw new AttendanceException("punch.network-invalid");
        }
        if (host.indexOf(':') < 0) {
            var parts = host.split("\\.", -1);
            if (parts.length != 4) {
                throw new AttendanceException("punch.network-invalid");
            }
            var out = new byte[4];
            for (var i = 0; i < 4; i++) {
                if (parts[i].isEmpty() || parts[i].length() > 3 || !parts[i].chars().allMatch(Character::isDigit)) {
                    throw new AttendanceException("punch.network-invalid");
                }
                var value = Integer.parseInt(parts[i]);
                if (value > 255) {
                    throw new AttendanceException("punch.network-invalid");
                }
                out[i] = (byte) value;
            }
            return out;
        }
        try {
            return InetAddress.getByName(host).getAddress();
        } catch (UnknownHostException e) {
            throw new AttendanceException("punch.network-invalid");
        }
    }
}
