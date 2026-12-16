package com.meetmehta.insightflow.identity.internal;

import com.meetmehta.insightflow.platform.api.Problems;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.http.*;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.registration.*;
import org.springframework.security.oauth2.client.web.HttpSessionOAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.oidc.user.OidcUserAuthority;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.logout.CookieClearingLogoutHandler;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.json.JsonMapper;

@Configuration
@EnableMethodSecurity
class SecurityConfig {
  private final String app;
  private final String issuer;
  private final JsonMapper mapper;

  SecurityConfig(
      @Value("${APP_URL:http://localhost:5173}") String app,
      @Value("${ISSUER_BASE:http://127.0.0.1:8180}") String base,
      JsonMapper mapper) {
    this.app = app;
    this.issuer = base + "/realms/insightflow";
    this.mapper = mapper;
  }

  @Bean
  ClientRegistrationRepository clients(
      @Value("${BFF_SECRET}") String secret,
      @Value("${PROVIDER_BASE:http://127.0.0.1:8180}") String provider) {
    String internal = provider + "/realms/insightflow/protocol/openid-connect/";
    return new InMemoryClientRegistrationRepository(
        ClientRegistration.withRegistrationId("keycloak")
            .clientId("insightflow")
            .clientSecret(secret)
            .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
            .scope("openid", "profile")
            .issuerUri(issuer)
            .authorizationUri(issuer + "/protocol/openid-connect/auth")
            .redirectUri(app + "/api/callback/keycloak")
            .tokenUri(internal + "token")
            .jwkSetUri(internal + "certs")
            .clientSettings(
                ClientRegistration.ClientSettings.builder().requireProofKey(true).build())
            .build());
  }

  @Bean
  SecurityFilterChain security(HttpSecurity http) throws Exception {
    var expired = new Cookie("JSESSIONID", "");
    expired.setPath("/api");
    expired.setMaxAge(0);
    expired.setHttpOnly(true);
    String logout =
        UriComponentsBuilder.fromUriString(issuer + "/protocol/openid-connect/logout")
            .queryParam("client_id", "insightflow")
            .queryParam("post_logout_redirect_uri", "{return}")
            .encode()
            .buildAndExpand(app + "/")
            .toUriString();
    return http.authorizeHttpRequests(
            a ->
                a.requestMatchers("/actuator/health", "/api/missing", "/error")
                    .permitAll()
                    .requestMatchers("/actuator/**")
                    .denyAll()
                    .anyRequest()
                    .authenticated())
        .requestCache(c -> c.disable())
        .exceptionHandling(
            e ->
                e.authenticationEntryPoint(
                        (req, res, ex) ->
                            problem(
                                res,
                                req.getRequestURI().startsWith("/actuator/")
                                    ? HttpStatus.NOT_FOUND
                                    : HttpStatus.UNAUTHORIZED))
                    .accessDeniedHandler(
                        (req, res, ex) ->
                            problem(
                                res,
                                req.getRequestURI().startsWith("/actuator/")
                                    ? HttpStatus.NOT_FOUND
                                    : HttpStatus.FORBIDDEN)))
        .oauth2Login(
            o ->
                o.authorizationEndpoint(a -> a.baseUri("/api/login"))
                    .redirectionEndpoint(r -> r.baseUri("/api/callback/*"))
                    .authorizedClientRepository(new HttpSessionOAuth2AuthorizedClientRepository())
                    .userInfoEndpoint(u -> u.userAuthoritiesMapper(SecurityConfig::mapRoles))
                    .defaultSuccessUrl(app + "/", true)
                    .failureUrl(app + "/?login=failed"))
        .logout(
            l ->
                l.logoutUrl("/api/logout")
                    .addLogoutHandler(new CookieClearingLogoutHandler(expired))
                    .logoutSuccessHandler((req, res, auth) -> res.sendRedirect(logout)))
        .build();
  }

  static Collection<GrantedAuthority> mapRoles(Collection<? extends GrantedAuthority> authorities) {
    var mapped = new ArrayList<GrantedAuthority>(authorities);
    for (var authority : authorities) {
      if (!(authority instanceof OidcUserAuthority oidc)) continue;
      var claims = oidc.getIdToken().getClaimAsStringList("app_roles");
      if (claims == null) continue;
      for (String role : claims) {
        if (Set.of("ANALYST", "ADMIN").contains(role))
          mapped.add(new SimpleGrantedAuthority("ROLE_" + role));
      }
    }
    return mapped;
  }

  private void problem(HttpServletResponse response, HttpStatus status) throws IOException {
    response.setStatus(status.value());
    response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
    mapper.writeValue(response.getOutputStream(), Problems.create(status));
  }
}
