package com.meetmehta.insightflow.identity.internal;

import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.dao.DataAccessException;
import org.springframework.http.*;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.oidc.web.logout.OidcClientInitiatedLogoutSuccessHandler;
import org.springframework.security.oauth2.client.registration.*;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.HttpSessionOAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.core.*;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.FormPostRedirectStrategy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.transaction.TransactionException;
import tools.jackson.databind.ObjectMapper;

@Configuration(proxyBeanMethods = false)
class SecurityConfig {
  private final ObjectMapper json;

  SecurityConfig(ObjectMapper json) {
    this.json = json;
  }

  @Bean
  ClientRegistrationRepository clients(
      @Value("${identity.client-secret}") String secret,
      @Value("${identity.issuer}") String issuer,
      @Value("${identity.internal}") String internal,
      @Value("${identity.origin}") String origin) {
    String protocol = "/protocol/openid-connect/";
    var keycloak =
        ClientRegistration.withRegistrationId("keycloak")
            .clientId("insightflow")
            .clientSecret(secret)
            .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
            .clientSettings(
                ClientRegistration.ClientSettings.builder().requireProofKey(true).build())
            .providerConfigurationMetadata(
                Map.of("end_session_endpoint", issuer + protocol + "logout"))
            .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
            .scope("openid", "email")
            .redirectUri(origin + "/login/oauth2/code/keycloak")
            .issuerUri(issuer)
            .authorizationUri(issuer + protocol + "auth")
            .tokenUri(internal + protocol + "token")
            .jwkSetUri(internal + protocol + "certs")
            .build();
    return new InMemoryClientRegistrationRepository(keycloak);
  }

  @Bean
  SecurityFilterChain security(
      HttpSecurity http,
      TeamAccess access,
      ClientRegistrationRepository clients,
      @Value("${identity.origin}") String origin)
      throws Exception {
    var loginRequests =
        new DefaultOAuth2AuthorizationRequestResolver(
            clients,
            DefaultOAuth2AuthorizationRequestResolver.DEFAULT_AUTHORIZATION_REQUEST_BASE_URI);
    // A provider session can outlive the app session. Every new login needs fresh credentials.
    loginRequests.setAuthorizationRequestCustomizer(
        builder -> builder.additionalParameters(params -> params.put("prompt", "login")));

    var logoutHandler = new OidcClientInitiatedLogoutSuccessHandler(clients);
    logoutHandler.setPostLogoutRedirectUri(origin + "/?logout=done");
    logoutHandler.setRedirectStrategy(new FormPostRedirectStrategy());

    return http.requestCache(cache -> cache.disable())
        .authorizeHttpRequests(
            routes -> routes.requestMatchers("/api/v1/**").authenticated().anyRequest().permitAll())
        .exceptionHandling(
            errors ->
                errors
                    .authenticationEntryPoint(
                        (req, res, error) -> problem(res, HttpStatus.UNAUTHORIZED))
                    .accessDeniedHandler(this::denied))
        .oauth2Login(
            login ->
                login
                    .authorizedClientRepository(new HttpSessionOAuth2AuthorizedClientRepository())
                    .authorizationEndpoint(
                        endpoint -> endpoint.authorizationRequestResolver(loginRequests))
                    .userInfoEndpoint(
                        info -> info.oidcUserService(request -> authenticate(request, access)))
                    .successHandler((req, res, auth) -> res.sendRedirect(origin + "/"))
                    .failureHandler(
                        (req, res, error) -> res.sendRedirect(origin + "/?login=failed")))
        .logout(logout -> logout.logoutUrl("/api/v1/logout").logoutSuccessHandler(logoutHandler))
        .build();
  }

  private OidcUser authenticate(OidcUserRequest request, TeamAccess access) {
    var user = new DefaultOidcUser(List.of(), request.getIdToken());
    try {
      access.admit(user);
      return user;
    } catch (DataAccessException | TransactionException unavailable) {
      throw new OAuth2AuthenticationException(new OAuth2Error("temporarily_unavailable"));
    }
  }

  private void denied(
      HttpServletRequest request, HttpServletResponse response, AccessDeniedException error)
      throws IOException {
    if (error instanceof TeamAccess.Revoked) {
      SecurityContextHolder.clearContext();
      var session = request.getSession(false);
      if (session != null) session.invalidate();
      problem(response, HttpStatus.UNAUTHORIZED);
    } else {
      problem(response, HttpStatus.FORBIDDEN);
    }
  }

  private void problem(HttpServletResponse response, HttpStatus status) throws IOException {
    var body = ProblemDetail.forStatus(status);
    body.setProperty("requestId", MDC.get("requestId"));
    body.setProperty("errorCode", status.name());
    response.setStatus(status.value());
    response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
    json.writeValue(response.getOutputStream(), body);
  }
}
