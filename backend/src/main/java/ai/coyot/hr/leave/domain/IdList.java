package ai.coyot.hr.leave.domain;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/** Ids kept as one text, separated by commas, so the audit log shows them like any other field. */
final class IdList {

    private IdList() {
    }

    static List<UUID> read(String text) {
        return text.isEmpty() ? List.of() : Arrays.stream(text.split(",")).map(UUID::fromString).toList();
    }

    static String write(Collection<UUID> ids) {
        return ids.stream().map(UUID::toString).collect(Collectors.joining(","));
    }
}
