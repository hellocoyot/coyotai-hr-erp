package ai.coyot.hr.employee.application;

/** Where an employee stands on signing in: no account, invited (no password yet), signed in, or access removed. */
public enum SignInState {
    NONE, INVITED, ACTIVE, REMOVED
}
