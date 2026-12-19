package ai.coyot.hr.employee.api;

import ai.coyot.hr.employee.application.EmployeeException;
import ai.coyot.hr.employee.application.SignInAccess;
import ai.coyot.hr.employee.application.SignInState;
import ai.coyot.hr.employee.domain.EmployeeJob;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** An employee's sign-in: the Access tab and the bulk invitation. Permissions are checked in the service. */
@RestController
@RequestMapping("/api/v1/employees")
class SignInController {

    /** {@code confirmLink}: HR has seen that the email already has an account and agrees to link it. */
    record InviteRequest(Boolean confirmLink) {
    }

    /** Either the ticked people, or the list filters (as on the Employees list). */
    record BulkRequest(List<UUID> ids, String q, UUID department, UUID branch, EmployeeJob.Status status,
            SignInState signIn) {
    }

    private static final Set<String> CONFLICTS = Set.of("access.already", "access.not-invited", "access.none",
            "employee.user-linked");

    private final SignInAccess signIn;

    SignInController(SignInAccess signIn) {
        this.signIn = signIn;
    }

    @GetMapping("/{id}/sign-in")
    SignInAccess.View get(@PathVariable UUID id) {
        return signIn.get(id);
    }

    @PostMapping("/{id}/sign-in/invite")
    SignInAccess.Outcome invite(@PathVariable UUID id, @RequestBody(required = false) InviteRequest body) {
        return signIn.invite(id, body != null && Boolean.TRUE.equals(body.confirmLink()));
    }

    @PostMapping("/{id}/sign-in/resend")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void resend(@PathVariable UUID id) {
        signIn.resend(id);
    }

    @PostMapping("/{id}/sign-in/remove")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@PathVariable UUID id) {
        signIn.remove(id);
    }

    @PostMapping("/sign-in/bulk-invite")
    SignInAccess.BulkResult bulk(@RequestBody BulkRequest body) {
        return signIn.bulkInvite(body.ids(), body.q(), body.department(), body.branch(), body.status(),
                body.signIn());
    }

    @ExceptionHandler
    ProblemDetail handle(EmployeeException error) {
        var problem = ProblemDetail.forStatus(CONFLICTS.contains(error.code()) ? HttpStatus.CONFLICT
                : HttpStatus.BAD_REQUEST);
        problem.setProperty("code", error.code());
        return problem;
    }
}
