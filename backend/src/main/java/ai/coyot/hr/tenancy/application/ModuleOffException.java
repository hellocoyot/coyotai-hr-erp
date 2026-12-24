package ai.coyot.hr.tenancy.application;

import org.springframework.http.HttpStatus;
import org.springframework.web.ErrorResponseException;

/** The company does not have the module this needs. Answered as a 403 with the code {@code module.off}. */
public class ModuleOffException extends ErrorResponseException {

    public ModuleOffException() {
        super(HttpStatus.FORBIDDEN);
        setDetail("This part is not switched on for your company.");
        getBody().setProperty("code", "module.off");
    }
}
