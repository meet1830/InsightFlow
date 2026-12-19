package com.meetmehta.insightflow.identity.internal;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.meetmehta.insightflow.DatabaseTest;
import jakarta.persistence.EntityManager;
import jakarta.servlet.http.Cookie;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.oidc.*;
import org.springframework.security.oauth2.core.oidc.user.*;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.session.Session;
import org.springframework.session.SessionRepository;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@Import(IdentityTest.AnalysisProbe.class)
@Transactional
class IdentityTest extends DatabaseTest {
  @RestController
  static class AnalysisProbe {
    @GetMapping("/api/v1/test/analysis")
    UUID analyze() {
      return access.requireAnalyst();
    }

    @Autowired TeamAccess access;
  }

  @Test
  void refusesAdminOnlyAtApiBoundary() throws Exception {
    var admin = user("admin", "1", true);
    access.admit(admin);
    mvc.perform(get("/api/v1/test/analysis").with(oidcLogin().oidcUser(admin)))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.errorCode").value("FORBIDDEN"));
  }

  @Autowired MockMvc mvc;
  @Autowired TeamAccess access;
  @Autowired JdbcTemplate db;
  @Autowired EntityManager entities;
  @Autowired SessionRepository<?> sessions;

  private <S extends Session> Cookie signIn(SessionRepository<S> sessions, OidcUser user) {
    access.admit(user);
    var auth = new OAuth2AuthenticationToken(user, user.getAuthorities(), "keycloak");
    var session = sessions.createSession();
    session.setAttribute(
        HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
        new SecurityContextImpl(auth));
    sessions.save(session);
    return new Cookie(
        "SESSION",
        Base64.getEncoder()
            .encodeToString(session.getId().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
  }

  private OidcUser user(String name, String subject, boolean verified) {
    var token =
        OidcIdToken.withTokenValue("test")
            .issuer("https://issuer.example.test")
            .subject(subject)
            .claim("email", name + "@example.test")
            .claim("email_verified", verified)
            .build();
    return new DefaultOidcUser(List.of(), token);
  }

  @AfterEach
  void clear() {
    SecurityContextHolder.clearContext();
  }

  @ParameterizedTest
  @CsvSource({"admin,true,false", "analyst,false,true", "both,true,true"})
  void checksEachRoleIndependently(String name, boolean administrator, boolean analyst)
      throws Exception {
    var user = user(name, name, true);
    access.admit(user);
    SecurityContextHolder.getContext()
        .setAuthentication(new OAuth2AuthenticationToken(user, user.getAuthorities(), "keycloak"));
    if (administrator) assertThat(access.requireAdministrator()).isNotNull();
    else assertThatThrownBy(access::requireAdministrator).isInstanceOf(AccessDeniedException.class);
    if (analyst) assertThat(access.requireAnalyst()).isNotNull();
    else assertThatThrownBy(access::requireAnalyst).isInstanceOf(AccessDeniedException.class);
    mvc.perform(get("/api/v1/me").with(oidcLogin().oidcUser(user)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.administrator").value(administrator))
        .andExpect(jsonPath("$.analyst").value(analyst))
        .andExpect(jsonPath("$.csrfToken").isNotEmpty());
  }

  @Test
  void rejectsUnverifiedUnknownAndReboundAccounts() {
    assertThatThrownBy(() -> access.admit(user("admin", "1", false)))
        .isInstanceOf(OAuth2AuthenticationException.class);
    assertThatThrownBy(() -> access.admit(user("unknown", "1", true)))
        .isInstanceOf(OAuth2AuthenticationException.class);
    access.admit(user("ADMIN", "1", true));
    assertThatThrownBy(() -> access.admit(user("admin", "2", true)))
        .isInstanceOf(OAuth2AuthenticationException.class);
  }

  @Test
  void rechecksRolesAndInvalidatesRevokedSession() throws Exception {
    var user = user("both", "1", true);
    var cookie = signIn(sessions, user);
    entities.flush();
    entities.clear();
    db.update("update membership set analyst=false where subject='1'");
    mvc.perform(get("/api/v1/me").cookie(cookie))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.analyst").value(false));
    db.update("update membership set active=false where subject='1'");
    mvc.perform(get("/api/v1/me").cookie(cookie))
        .andExpect(status().isUnauthorized())
        .andExpect(cookie().maxAge("SESSION", 0));
    db.update("update membership set active=true where subject='1'");
    mvc.perform(get("/api/v1/me").cookie(cookie)).andExpect(status().isUnauthorized());
  }

  @Test
  void requiresCsrfAndEndsSession() throws Exception {
    mvc.perform(get("/api/v1/me"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"))
        .andExpect(jsonPath("$.requestId").isNotEmpty());
    var cookie = signIn(sessions, user("admin", "1", true));
    mvc.perform(post("/api/v1/logout").cookie(cookie)).andExpect(status().isForbidden());
    mvc.perform(get("/api/v1/me").cookie(cookie)).andExpect(status().isOk());
    mvc.perform(post("/api/v1/logout").cookie(cookie).with(csrf()))
        .andExpect(status().isOk())
        .andExpect(cookie().maxAge("SESSION", 0))
        .andExpect(
            content()
                .string(org.hamcrest.Matchers.containsString("/protocol/openid-connect/logout")));
    mvc.perform(get("/api/v1/me").cookie(cookie)).andExpect(status().isUnauthorized());
  }

  @Test
  void startsFreshLoginWithProofKey() throws Exception {
    String redirect =
        mvc.perform(get("/oauth2/authorization/keycloak"))
            .andExpect(status().is3xxRedirection())
            .andExpect(cookie().httpOnly("SESSION", true))
            .andReturn()
            .getResponse()
            .getRedirectedUrl();
    assertThat(redirect)
        .contains("code_challenge_method=S256", "code_challenge=", "prompt=login")
        .doesNotContain("client_secret", "code_verifier");
  }

  @Test
  void failsClosedWhenMembershipStorageIsUnavailable() throws Exception {
    db.execute("alter table membership rename to unavailable");
    mvc.perform(get("/api/v1/me").with(oidcLogin().oidcUser(user("admin", "1", true))))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.errorCode").value("SERVICE_UNAVAILABLE"));
  }
}
