package ai.coyot.hr.jobs;

public class JobException extends RuntimeException {

    private final String code;

    public JobException(String code) {
        super(code);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
