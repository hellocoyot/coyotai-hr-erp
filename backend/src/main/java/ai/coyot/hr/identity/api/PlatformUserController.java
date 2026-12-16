package ai.coyot.hr.identity.api;

import ai.coyot.hr.identity.application.AccountService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Platform admins only (enforced in SecurityConfig). */
@RestController
@RequestMapping("/api/platform/v1/users")
class PlatformUserController {

    record InviteRequest(@NotBlank @Email @Size(max = 254) String email, @NotBlank @Size(max = 200) String fullName) {
    }

    record Invited(UUID id) {
    }

    private final AccountService accounts;

    PlatformUserController(AccountService accounts) {
        this.accounts = accounts;
    }

    @PostMapping("/invitations")
    @ResponseStatus(HttpStatus.CREATED)
    Invited invite(@Valid @RequestBody InviteRequest body) {
        return new Invited(accounts.invite(body.email(), body.fullName(), false));
    }
}
