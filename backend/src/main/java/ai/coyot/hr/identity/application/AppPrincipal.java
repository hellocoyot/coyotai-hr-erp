package ai.coyot.hr.identity.application;

import java.io.Serializable;
import java.security.Principal;
import java.util.UUID;

/** The signed-in person, as kept in the server-side session. */
public record AppPrincipal(UUID id, String email, String fullName, boolean platformAdmin,
        boolean platformSupport) implements Principal, Serializable {

    /** Anyone who may enter the platform area. */
    public boolean platformUser() {
        return platformAdmin || platformSupport;
    }

    @Override
    public String getName() {
        return id.toString();
    }
}
