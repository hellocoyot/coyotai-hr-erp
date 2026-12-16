package com.company.hrerp.identity.provisioning;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * Talks to the Keycloak admin API with a dedicated service account (client credentials) that holds only the
 * realm-management roles manage-users, view-users and query-users. It has no other rights in the realm.
 */
@Component
public class KeycloakLoginProvider implements LoginProvider {
    private final RestClient http;
    private final String realm, clientId, clientSecret;

    public KeycloakLoginProvider(@Value("${erp.provisioning.keycloak-url:http://localhost:8180}") String baseUrl,
            @Value("${erp.provisioning.realm:hrerp}") String realm,
            @Value("${erp.provisioning.client-id:hrerp-provisioner}") String clientId,
            @Value("${erp.provisioning.client-secret:}") String clientSecret) {
        var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        var factory = new JdkClientHttpRequestFactory(client);
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.http = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
        this.realm = realm; this.clientId = clientId; this.clientSecret = clientSecret;
    }

    @Override public boolean enabled() { return !clientSecret.isBlank(); }

    private String token() {
        var form = new LinkedMultiValueMap<String, String>();
        form.add("grant_type", "client_credentials"); form.add("client_id", clientId); form.add("client_secret", clientSecret);
        try {
            var body = http.post().uri("/realms/{realm}/protocol/openid-connect/token", realm)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED).body(form).retrieve().body(Map.class);
            Object token = body == null ? null : body.get("access_token");
            if (!(token instanceof String value) || value.isBlank()) throw new ProviderException("No access token returned");
            return value;
        } catch (RestClientResponseException e) {
            throw new ProviderException("Token request refused with HTTP " + e.getStatusCode().value());
        } catch (RuntimeException e) {
            if (e instanceof ProviderException p) throw p;
            throw new ProviderException("Sign-in system unreachable: " + e.getClass().getSimpleName());
        }
    }

    @Override public String create(NewLogin login) {
        String bearer = token();
        Map<String, Object> user = Map.of("username", login.username(), "email", login.username(),
                "firstName", login.firstName(), "lastName", login.lastName(), "enabled", true, "emailVerified", false,
                "requiredActions", List.of("UPDATE_PASSWORD"),
                "credentials", List.of(Map.of("type", "password", "value", login.temporaryPassword(), "temporary", true)));
        try {
            URI location = http.post().uri("/admin/realms/{realm}/users", realm).header("Authorization", "Bearer " + bearer)
                    .contentType(MediaType.APPLICATION_JSON).body(user).retrieve().toBodilessEntity().getHeaders().getLocation();
            if (location == null || location.getPath() == null) throw new ProviderException("No user id returned");
            String path = location.getPath();
            return path.substring(path.lastIndexOf('/') + 1);
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() == 409) throw new LoginExistsException();
            throw new ProviderException("User creation refused with HTTP " + e.getStatusCode().value());
        } catch (RuntimeException e) {
            if (e instanceof ProviderException p) throw p;
            throw new ProviderException("Sign-in system unreachable: " + e.getClass().getSimpleName());
        }
    }

    @Override public java.util.Optional<ExistingLogin> find(String username) {
        String bearer = token();
        try {
            // Exact match on the username first, then on the email address.
            for (String field : new String[] {"username", "email"}) {
                List<?> found = http.get().uri(b -> b.path("/admin/realms/{realm}/users").queryParam(field, "{value}")
                                .queryParam("exact", "true").build(realm, username))
                        .header("Authorization", "Bearer " + bearer).retrieve().body(List.class);
                if (found == null) continue;
                for (Object item : found) {
                    if (!(item instanceof Map<?, ?> user) || !(user.get("id") instanceof String id) || id.isBlank()) continue;
                    return java.util.Optional.of(new ExistingLogin(id, text(user.get("firstName")), text(user.get("lastName")),
                            Boolean.TRUE.equals(user.get("enabled"))));
                }
            }
            return java.util.Optional.empty();
        } catch (RestClientResponseException e) {
            throw new ProviderException("User lookup refused with HTTP " + e.getStatusCode().value());
        } catch (RuntimeException e) {
            if (e instanceof ProviderException p) throw p;
            throw new ProviderException("Sign-in system unreachable: " + e.getClass().getSimpleName());
        }
    }
    private static String text(Object value) { return value instanceof String s ? s : ""; }

    @Override public void delete(String subject) {
        String bearer = token();
        try {
            http.delete().uri("/admin/realms/{realm}/users/{id}", realm, subject)
                    .header("Authorization", "Bearer " + bearer).retrieve().toBodilessEntity();
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() == 404) return;
            throw new ProviderException("User removal refused with HTTP " + e.getStatusCode().value());
        } catch (RuntimeException e) {
            throw new ProviderException("Sign-in system unreachable: " + e.getClass().getSimpleName());
        }
    }
}
