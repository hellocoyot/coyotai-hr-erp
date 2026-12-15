package com.company.hrerp.infrastructure.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.web.util.UriComponentsBuilder;

class SingleLogoutSuccessHandlerTest {
    private static final String END = "https://identity.example.test/realms/hrerp/protocol/openid-connect/logout";
    private static final String BACK = "https://app.example.test/";

    private static UsernamePasswordAuthenticationToken oidcSignIn(String tokenValue) {
        var idToken = new OidcIdToken(tokenValue, Instant.now(), Instant.now().plusSeconds(300), Map.of("sub", "user-1"));
        var user = new DefaultOidcUser(AuthorityUtils.NO_AUTHORITIES, idToken);
        return new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities());
    }
    private static Map<String, List<String>> query(String url) {
        return UriComponentsBuilder.fromUri(URI.create(url)).build().getQueryParams();
    }

    @Test void signOutSendsTheBrowserToTheSignInSystemWithTheIdTokenHint() {
        var handler = new SingleLogoutSuccessHandler(END, "hrerp-web", BACK);
        String url = handler.redirectUrl(oidcSignIn("header.payload.signature"));
        assertThat(url).startsWith(END + "?");
        var q = query(url);
        assertThat(q.get("id_token_hint")).containsExactly("header.payload.signature");
        assertThat(q.get("client_id")).containsExactly("hrerp-web");
        assertThat(q.get("post_logout_redirect_uri")).containsExactly(BACK);
    }

    @Test void withoutAnIdTokenTheHintIsLeftOutInsteadOfBeingInvented() {
        var handler = new SingleLogoutSuccessHandler(END, "hrerp-web", BACK);
        for (var authentication : new org.springframework.security.core.Authentication[] {
                null, new UsernamePasswordAuthenticationToken("plain-principal", null) }) {
            var q = query(handler.redirectUrl(authentication));
            assertThat(q).doesNotContainKey("id_token_hint");
            assertThat(q.get("client_id")).containsExactly("hrerp-web");
        }
    }

    @Test void theResponseIsAnUncachedJsonBodyWithTheAddress() throws Exception {
        var handler = new SingleLogoutSuccessHandler(END, "hrerp-web", BACK);
        var response = new MockHttpServletResponse();
        handler.onLogoutSuccess(new MockHttpServletRequest(), response, oidcSignIn("a.b.c"));
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getHeader("Cache-Control")).contains("no-store");
        assertThat(response.getContentAsString()).startsWith("{\"redirectUrl\":\"" + END + "?").endsWith("\"}").contains("id_token_hint=a.b.c");
    }

    @Test void awkwardCharactersCannotBreakOutOfTheAddressOrTheJson() throws Exception {
        var handler = new SingleLogoutSuccessHandler(END, "hrerp-web", "https://app.example.test/?next=a b&x=\"1\"\\");
        var response = new MockHttpServletResponse();
        handler.onLogoutSuccess(new MockHttpServletRequest(), response, oidcSignIn("a.b.c"));
        String body = response.getContentAsString();
        // Exactly one JSON string: the only quotes are the four that frame the key and the value.
        assertThat(body.chars().filter(c -> c == '"').count()).isEqualTo(4);
        assertThat(body).doesNotContain("\\");
        var q = query(body.substring("{\"redirectUrl\":\"".length(), body.length() - 2));
        assertThat(q.keySet()).containsExactlyInAnyOrder("client_id", "post_logout_redirect_uri", "id_token_hint");
    }
}
