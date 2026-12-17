package ai.coyot.hr.notification;

import java.util.Map;
import java.util.UUID;

/** One message to one person in the current company. */
public record Notice(UUID userId, String type, Map<String, String> params, String link) {
}
