package ai.coyot.hr.identity.api;

import ai.coyot.hr.identity.application.AccountService;
import ai.coyot.hr.identity.application.AppPrincipal;
import ai.coyot.hr.identity.application.LoginService;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
class AuthController {

    record LoginRequest(@NotBlank @Size(max = 254) String email, @NotBlank @Size(max = 1000) String password) {
    }

    record ForgotRequest(@NotBlank @Size(max = 254) String email) {
    }

    record SetPasswordRequest(@NotBlank @Size(max = 100) String token, @NotNull @Size(max = 1000) String password) {
    }

    record Me(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String email,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String fullName,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean platformAdmin,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean platformSupport) {

        static Me of(AppPrincipal principal) {
            return new Me(principal.email(), principal.fullName(), principal.platformAdmin(), principal.platformSupport());
        }
    }

    private final LoginService logins;
    private final AccountService accounts;
    private final HttpSessionSecurityContextRepository contexts = new HttpSessionSecurityContextRepository();
    private final CsrfAuthenticationStrategy rotateCsrf;
    private final CsrfTokenRepository csrfTokens;

    AuthController(LoginService logins, AccountService accounts, CsrfTokenRepository csrfTokens) {
        this.logins = logins;
        this.accounts = accounts;
        this.rotateCsrf = new CsrfAuthenticationStrategy(csrfTokens);
        this.csrfTokens = csrfTokens;
    }

    @PostMapping("/login")
    @ApiResponse(responseCode = "200", content = @Content(schema = @Schema(implementation = Me.class)))
    ResponseEntity<?> login(@Valid @RequestBody LoginRequest body, HttpServletRequest request,
            HttpServletResponse response) {
        var principal = logins.login(body.email(), body.password(), request.getRemoteAddr(),
                request.getHeader("User-Agent"));
        if (principal.isEmpty()) {
            var problem = ProblemDetail.forStatus(HttpStatus.UNAUTHORIZED);
            problem.setProperty("code", "login.failed");
            return ResponseEntity.of(problem).build();
        }
        var user = principal.get();
        var authentication = UsernamePasswordAuthenticationToken.authenticated(user, null,
                user.platformAdmin()
                        ? AuthorityUtils.createAuthorityList("ROLE_PLATFORM_ADMIN")
                        : user.platformSupport()
                                ? AuthorityUtils.createAuthorityList("ROLE_PLATFORM_SUPPORT")
                                : new ArrayList<>());
        // A new session id on sign-in, so an id planted beforehand is useless.
        if (request.getSession(false) != null) {
            request.changeSessionId();
        }
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        contexts.saveContext(context, request, response);
        rotateCsrf.onAuthentication(authentication, request, response);
        return ResponseEntity.ok(Me.of(user));
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(HttpServletRequest request, HttpServletResponse response) {
        new SecurityContextLogoutHandler().logout(request, response,
                SecurityContextHolder.getContext().getAuthentication());
        csrfTokens.saveToken(null, request, response);
    }

    @GetMapping("/me")
    Me me(@AuthenticationPrincipal AppPrincipal principal) {
        return Me.of(principal);
    }

    @GetMapping("/me/sign-ins")
    List<LoginService.SignIn> signIns(@AuthenticationPrincipal AppPrincipal principal) {
        return logins.recentSignIns(principal.id());
    }

    @PostMapping("/password/forgot")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void forgot(@Valid @RequestBody ForgotRequest body) {
        accounts.forgotPassword(body.email());
    }

    @PostMapping("/password/set")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void setPassword(@Valid @RequestBody SetPasswordRequest body) {
        accounts.setPassword(body.token(), body.password());
    }
}
