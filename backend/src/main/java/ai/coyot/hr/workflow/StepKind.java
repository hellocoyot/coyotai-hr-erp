package ai.coyot.hr.workflow;

/** Who decides one step of an approval chain. */
public enum StepKind {
    /** Anyone who holds a chosen role. */
    ROLE,
    /** One named person. */
    PERSON,
    /** The requester's reporting manager (needs the employee module). */
    REPORTING_MANAGER,
    /** The reporting manager's own manager (needs the employee module). */
    MANAGERS_MANAGER,
    /** The head of the requester's department (needs the employee module). */
    DEPARTMENT_HEAD,
    /** Any Company admin. */
    COMPANY_ADMINS
}
