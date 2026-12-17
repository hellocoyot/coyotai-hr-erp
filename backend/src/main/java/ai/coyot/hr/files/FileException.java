package ai.coyot.hr.files;

/** A file was refused. The code picks the translated message. */
public class FileException extends RuntimeException {

    private final String code;

    public FileException(String code) {
        super(code);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
