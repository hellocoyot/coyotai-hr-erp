package ai.coyot.hr.platform.api;

import ai.coyot.hr.identity.application.AppPrincipal;
import ai.coyot.hr.platform.application.SupportService;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** "View as": platform admins only (enforced in SecurityConfig). */
@RestController
@RequestMapping("/api/platform/v1/support")
class SupportController {

    @Schema(name = "StartViewingRequest")
    record StartRequest(@NotNull UUID companyId, String reason) {
    }

    private final SupportService support;

    SupportController(SupportService support) {
        this.support = support;
    }

    @GetMapping("/current")
    ResponseEntity<SupportService.Session> current(@AuthenticationPrincipal AppPrincipal admin) {
        return support.current(admin.id()).map(ResponseEntity::ok).orElse(ResponseEntity.noContent().build());
    }

    @PostMapping("/sessions")
    @ResponseStatus(HttpStatus.CREATED)
    SupportService.Session start(@AuthenticationPrincipal AppPrincipal admin, @Valid @RequestBody StartRequest body) {
        return support.start(admin.id(), body.companyId(), body.reason());
    }

    @PostMapping("/current/extend")
    SupportService.Session extend(@AuthenticationPrincipal AppPrincipal admin) {
        return support.extend(admin.id());
    }

    @PostMapping("/current/stop")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void stop(@AuthenticationPrincipal AppPrincipal admin) {
        support.stop(admin.id());
    }
}
