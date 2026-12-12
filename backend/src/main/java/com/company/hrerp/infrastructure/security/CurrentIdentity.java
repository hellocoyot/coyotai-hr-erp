package com.company.hrerp.infrastructure.security;

import com.company.hrerp.shared.exception.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

@Component
public class CurrentIdentity {
    public record Identity(String issuer, String subject) {}
    public Identity required() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken token && auth.isAuthenticated()) {
            return new Identity(token.getToken().getIssuer().toString(), token.getToken().getSubject());
        }
        if (auth != null && auth.isAuthenticated() && auth.getPrincipal() instanceof OidcUser user) {
            return new Identity(user.getIssuer().toString(), user.getSubject());
        }
        throw new ApiException(HttpStatus.UNAUTHORIZED, "AUTHENTICATION_REQUIRED", "Sign in to continue.");
    }
}
