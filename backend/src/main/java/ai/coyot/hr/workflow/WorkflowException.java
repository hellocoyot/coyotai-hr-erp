package ai.coyot.hr.workflow;

/** A request or setting was refused. The code picks the translated message. */
public class WorkflowException extends RuntimeException {

    private final String code;

    public WorkflowException(String code) {
        super(code);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
