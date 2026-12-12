package com.company.hrerp.identity.authentication;

import java.util.Map;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
public class SessionController {
    @GetMapping("/session")
    public Map<String, Object> session(Authentication auth, CsrfToken csrf) {
        return Map.of("authenticated", auth != null && auth.isAuthenticated() && !(auth instanceof AnonymousAuthenticationToken),
                "csrfToken", csrf.getToken(), "csrfHeader", csrf.getHeaderName(),
                "loginUrl", "/oauth2/authorization/erp");
    }
}
