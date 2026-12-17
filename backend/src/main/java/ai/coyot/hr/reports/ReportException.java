package ai.coyot.hr.reports;

public class ReportException extends RuntimeException {

    private final String code;

    public ReportException(String code) {
        super(code);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
