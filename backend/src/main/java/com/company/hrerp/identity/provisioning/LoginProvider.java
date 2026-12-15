package com.company.hrerp.identity.provisioning;

/**
 * The sign-in system (Keycloak) as the application needs it: create a login with a temporary password, and
 * remove it again if the database part of provisioning fails. Nothing here ever stores or logs a password.
 */
public interface LoginProvider {
    record NewLogin(String username, String firstName, String lastName, String temporaryPassword) {}
    /** The sign-in system already has a login with this username or email. */
    class LoginExistsException extends RuntimeException {}
    /** The sign-in system could not be reached or refused the request. The message never contains secrets. */
    class ProviderException extends RuntimeException {
        public ProviderException(String message) { super(message); }
    }
    /** False when the application has no credentials for the sign-in system, so provisioning is unavailable. */
    boolean enabled();
    /** Creates an enabled login that must change its password at first sign-in; returns its subject (user id). */
    String create(NewLogin login);
    /** Removes a login created by {@link #create}. Used only to undo a failed provisioning. */
    void delete(String subject);
}
