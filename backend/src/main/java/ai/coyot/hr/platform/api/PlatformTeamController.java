package ai.coyot.hr.platform.api;

import ai.coyot.hr.identity.application.AppPrincipal;
import ai.coyot.hr.identity.application.UserDirectory;
import ai.coyot.hr.identity.domain.PlatformRole;
import ai.coyot.hr.platform.application.PlatformTeamService;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Platform admins only (enforced in SecurityConfig). */
@RestController
@RequestMapping("/api/platform/v1/users")
class PlatformTeamController {

    @Schema(name = "AddPlatformUserRequest")
    record AddRequest(@NotBlank @Email @Size(max = 254) String email, @NotBlank @Size(max = 200) String fullName,
            @NotNull PlatformRole role) {
    }

    @Schema(name = "ChangePlatformRoleRequest")
    record ChangeRequest(@NotNull PlatformRole role) {
    }

    @Schema(name = "PlatformPerson")
    record Person(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String email,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String fullName,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) PlatformRole role,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String status) {

        static Person of(UserDirectory.PlatformPerson person) {
            return new Person(person.id(), person.email(), person.fullName(), person.role(), person.status());
        }
    }

    @Schema(name = "CreatedPlatformUser")
    record Created(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id) {
    }

    private final PlatformTeamService team;

    PlatformTeamController(PlatformTeamService team) {
        this.team = team;
    }

    @GetMapping
    List<Person> list() {
        return team.list().stream().map(Person::of).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    Created add(@AuthenticationPrincipal AppPrincipal admin, @Valid @RequestBody AddRequest body) {
        return new Created(team.add(admin.id(), body.email(), body.fullName(), body.role()));
    }

    @PutMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void change(@AuthenticationPrincipal AppPrincipal admin, @PathVariable UUID id,
            @Valid @RequestBody ChangeRequest body) {
        team.change(admin.id(), id, body.role());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@AuthenticationPrincipal AppPrincipal admin, @PathVariable UUID id) {
        team.remove(admin.id(), id);
    }
}
