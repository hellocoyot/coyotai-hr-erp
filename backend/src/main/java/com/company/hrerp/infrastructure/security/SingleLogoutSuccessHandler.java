package com.company.hrerp.infrastructure.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.authentication.logout.LogoutSuccessHandler;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Ends the sign-in system's session as well as the application's. Without this, "Sign out" only cleared the
 * application session and the next "Sign in" was silently accepted because Keycloak still remembered the person.
 *
 * The browser has to visit the sign-in system's end-session address itself, so the response is a small JSON body with
 * that address (the page does a normal navigation to it). It carries the ID token hint when the person signed in through
 * the browser; without it Keycloak asks "Do you want to sign out?" instead of doing it silently, which is still safe.
 */
public class SingleLogoutSuccessHandler implements LogoutSuccessHandler {
    private final String endSessionUri, clientId, postLogoutRedirectUri;

    public SingleLogoutSuccessHandler(String endSessionUri, String clientId, String postLogoutRedirectUri) {
        this.endSessionUri = endSessionUri; this.clientId = clientId; this.postLogoutRedirectUri = postLogoutRedirectUri;
    }

    String redirectUrl(Authentication authentication) {
        var url = UriComponentsBuilder.fromUriString(endSessionUri)
                .queryParam("client_id", clientId).queryParam("post_logout_redirect_uri", postLogoutRedirectUri);
        if (authentication != null && authentication.getPrincipal() instanceof OidcUser user && user.getIdToken() != null)
            url.queryParam("id_token_hint", user.getIdToken().getTokenValue());
        return url.encode().build().toUriString();
    }

    @Override public void onLogoutSuccess(HttpServletRequest request, HttpServletResponse response, Authentication authentication)
            throws IOException {
        // The encoded address contains no quote or backslash, so it can be placed in JSON as it is.
        byte[] body = ("{\"redirectUrl\":\"" + redirectUrl(authentication) + "\"}").getBytes(StandardCharsets.UTF_8);
        response.setStatus(HttpServletResponse.SC_OK);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        // The address can contain the ID token hint, so it must never be cached.
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Pragma", "no-cache");
        response.getOutputStream().write(body);
    }
}
