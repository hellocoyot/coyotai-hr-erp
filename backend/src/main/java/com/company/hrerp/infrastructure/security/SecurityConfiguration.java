package com.company.hrerp.infrastructure.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.oauth2.core.*;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.oauth2.client.registration.*;
import org.springframework.security.oauth2.core.AuthorizationGrantType;

@Configuration
@EnableMethodSecurity
public class SecurityConfiguration {
    @Bean ClientRegistrationRepository clients(
            @Value("${spring.security.oauth2.client.registration.erp.client-id}") String clientId,
            @Value("${spring.security.oauth2.client.registration.erp.client-secret}") String clientSecret,
            @Value("${spring.security.oauth2.client.registration.erp.redirect-uri}") String redirectUri,
            @Value("${erp.security.issuer}") String issuer,
            @Value("${spring.security.oauth2.client.provider.erp.token-uri}") String tokenUri,
            @Value("${spring.security.oauth2.client.provider.erp.user-info-uri}") String userInfoUri,
            @Value("${erp.security.jwk-set-uri}") String jwkUri) {
        // Explicit metadata avoids startup discovery while retaining ID-token issuer validation.
        return new InMemoryClientRegistrationRepository(ClientRegistration.withRegistrationId("erp")
                .clientId(clientId).clientSecret(clientSecret)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri(redirectUri).scope("openid", "profile", "email")
                .issuerUri(issuer).authorizationUri(issuer + "/protocol/openid-connect/auth")
                .tokenUri(tokenUri).jwkSetUri(jwkUri).userInfoUri(userInfoUri)
                .userNameAttributeName("sub").clientName("HR ERP").build());
    }
    @Bean JwtDecoder jwtDecoder(@Value("${erp.security.jwk-set-uri}") String jwkUri,
            @Value("${erp.security.issuer}") String issuer, @Value("${erp.security.audience}") String audience) {
        var decoder = NimbusJwtDecoder.withJwkSetUri(jwkUri).build();
        OAuth2TokenValidator<Jwt> audienceValidator = jwt -> jwt.getAudience().contains(audience)
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Invalid audience", null));
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(issuer), audienceValidator));
        return decoder;
    }

    @Bean SingleLogoutSuccessHandler singleLogout(
            @Value("${erp.security.end-session-uri}") String endSessionUri,
            @Value("${spring.security.oauth2.client.registration.erp.client-id}") String clientId,
            @Value("${erp.security.post-logout-redirect-uri}") String postLogoutRedirectUri) {
        return new SingleLogoutSuccessHandler(endSessionUri, clientId, postLogoutRedirectUri);
    }

    @Bean SecurityFilterChain security(HttpSecurity http, SingleLogoutSuccessHandler singleLogout) throws Exception {
        return http
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/actuator/health", "/actuator/health/**", "/api/v1/auth/session", "/error").permitAll()
                .requestMatchers("/oauth2/**", "/login/**").permitAll()
                // Signed in is enough to reach the platform routes; whether the person is a platform administrator is
                // decided by the database (platform_admins), never by token claims, and checked again in every function.
                .requestMatchers("/api/v1/platform/**").authenticated()
                .requestMatchers(HttpMethod.GET, "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").authenticated()
                .requestMatchers("/api/v1/me/**", "/api/v1/tenant/**").authenticated()
                .anyRequest().denyAll())
            .oauth2Login(login -> login.defaultSuccessUrl("/", true))
            .oauth2ResourceServer(resource -> resource.jwt(jwt -> {}))
            // A bearer header is immune to CSRF; cookie-authenticated writes still require a token.
            .csrf(csrf -> csrf.ignoringRequestMatchers(request -> {
                String authorization = request.getHeader("Authorization");
                return authorization != null && authorization.regionMatches(true, 0, "Bearer ", 0, 7);
            }))
            .exceptionHandling(errors -> errors
                .authenticationEntryPoint((req, res, ex) -> SecurityProblem.write(res, 401, "AUTHENTICATION_REQUIRED"))
                .accessDeniedHandler((req, res, ex) -> SecurityProblem.write(res, 403, "ACCESS_DENIED")))
            .logout(logout -> logout.logoutUrl("/api/v1/auth/logout")
                .invalidateHttpSession(true).deleteCookies("JSESSIONID")
                .logoutSuccessHandler(singleLogout))
            .build();
    }
}
