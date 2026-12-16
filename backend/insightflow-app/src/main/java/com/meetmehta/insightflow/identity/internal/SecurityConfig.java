package com.meetmehta.insightflow.identity.internal;

import com.meetmehta.insightflow.platform.api.ApiProblems;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.*;
import org.springframework.context.annotation.*;
import org.springframework.http.*;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.web.HttpSessionOAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.core.oidc.user.OidcUserAuthority;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.logout.CookieClearingLogoutHandler;
import tools.jackson.databind.json.JsonMapper;

@Configuration
@EnableMethodSecurity
class SecurityConfig {
  private final KeycloakClientConfig client;
  private final JsonMapper mapper;

  SecurityConfig(KeycloakClientConfig client, JsonMapper mapper) {
    this.client = client;
    this.mapper = mapper;
  }

  @Bean
  SecurityFilterChain security(HttpSecurity http) throws Exception {
    configureAuthorization(http);
    configureErrorHandling(http);
    configureLogin(http);
    configureLogout(http);
    return http.build();
  }

  private void configureAuthorization(HttpSecurity http) throws Exception {
    http.authorizeHttpRequests(
            a ->
                a.requestMatchers("/actuator/health", "/api/missing", "/error")
                    .permitAll()
                    .requestMatchers("/actuator/**")
                    .denyAll()
                    .anyRequest()
                    .authenticated())
        .requestCache(c -> c.disable());
  }

  private void configureErrorHandling(HttpSecurity http) throws Exception {
    http.exceptionHandling(
        errors ->
            errors
                .authenticationEntryPoint(
                    (req, res, ex) -> problem(req, res, HttpStatus.UNAUTHORIZED))
                .accessDeniedHandler((req, res, ex) -> problem(req, res, HttpStatus.FORBIDDEN)));
  }

  private void configureLogin(HttpSecurity http) throws Exception {
    http.oauth2Login(
        o ->
            o.authorizationEndpoint(a -> a.baseUri("/api/login"))
                .redirectionEndpoint(r -> r.baseUri("/api/callback/*"))
                .authorizedClientRepository(new HttpSessionOAuth2AuthorizedClientRepository())
                .userInfoEndpoint(u -> u.userAuthoritiesMapper(SecurityConfig::mapRoles))
                .defaultSuccessUrl(client.successUrl(), true)
                .failureUrl(client.failureUrl()));
  }

  private void configureLogout(HttpSecurity http) throws Exception {
    var expired = new Cookie("JSESSIONID", "");
    expired.setPath("/api");
    expired.setMaxAge(0);
    expired.setHttpOnly(true);
    String logout = client.logoutUrl();
    http.logout(
        l ->
            l.logoutUrl("/api/logout")
                .addLogoutHandler(new CookieClearingLogoutHandler(expired))
                .logoutSuccessHandler((req, res, auth) -> res.sendRedirect(logout)));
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

  private void problem(HttpServletRequest request, HttpServletResponse response, HttpStatus failure)
      throws IOException {
    HttpStatus status =
        request.getRequestURI().startsWith("/actuator/") ? HttpStatus.NOT_FOUND : failure;
    response.setStatus(status.value());
    response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
    mapper.writeValue(response.getOutputStream(), ApiProblems.create(status));
  }
}
