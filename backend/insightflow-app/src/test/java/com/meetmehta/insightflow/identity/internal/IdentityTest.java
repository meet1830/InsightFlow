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
import java.util.concurrent.*;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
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
    admin = access.admit(admin);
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
    user = access.admit(user);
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
    user = access.admit(user);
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
    var admin = access.admit(user("admin", "1", true));
    db.execute("alter table membership rename to unavailable");
    mvc.perform(get("/api/v1/me").with(oidcLogin().oidcUser(admin)))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.errorCode").value("SERVICE_UNAVAILABLE"));
  }

  private static final String TEAM = "/api/v1/team";

  private UUID activeId(String name) {
    entities.flush();
    return db.queryForObject(
        "select id from membership where active and email=?", UUID.class, name + "@example.test");
  }

  private MockHttpServletRequestBuilder add(Cookie caller, String body) {
    return post(TEAM).cookie(caller).with(csrf()).contentType("application/json").content(body);
  }

  @Test
  void limitsTeamOperationsToAdministratorsAndRequiresCsrf() throws Exception {
    var analyst = signIn(sessions, user("analyst", "2", true));
    var admin = signIn(sessions, user("admin", "1", true));
    String body = "{\"email\":\"outside@example.test\"}";
    String target = TEAM + "/" + activeId("analyst");
    mvc.perform(get(TEAM)).andExpect(status().isUnauthorized());
    mvc.perform(get(TEAM).cookie(analyst)).andExpect(status().isForbidden());
    mvc.perform(add(analyst, body)).andExpect(status().isForbidden());
    mvc.perform(delete(target).cookie(analyst).with(csrf())).andExpect(status().isForbidden());
    mvc.perform(post(TEAM).cookie(admin).contentType("application/json").content(body))
        .andExpect(status().isForbidden());
    mvc.perform(delete(target).cookie(admin)).andExpect(status().isForbidden());
    mvc.perform(get(TEAM).with(oidcLogin().oidcUser(user("admin", "1", true))))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void admitsOnlyNewAnalystsAndRejectsExtraFields() throws Exception {
    var admin = signIn(sessions, user("admin", "1", true));
    mvc.perform(add(admin, "{\"email\":\"bad\"}")).andExpect(status().isBadRequest());
    mvc.perform(add(admin, "{\"email\":\"outside@example.test\",\"administrator\":true}"))
        .andExpect(status().isBadRequest());
    mvc.perform(add(admin, "{\"email\":\"admin@example.test\"}")).andExpect(status().isConflict());
    mvc.perform(add(admin, "{\"email\":\" Outside@Example.Test \"}"))
        .andExpect(status().isCreated());
    mvc.perform(add(admin, "{\"email\":\"outside@example.test\"}"))
        .andExpect(status().isConflict());
    mvc.perform(get(TEAM).cookie(admin))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].removable").value(false))
        .andExpect(jsonPath("$[3].email").value("outside@example.test"))
        .andExpect(jsonPath("$[3].signedInBefore").value(false))
        .andExpect(jsonPath("$[3].administrator").value(false))
        .andExpect(jsonPath("$[3].analyst").value(true))
        .andExpect(jsonPath("$[0].subject").doesNotExist());
  }

  @Test
  @Transactional(propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
  void onlyOneConcurrentAdmissionSucceeds() throws Exception {
    // Worker requests use independent transactions and cannot see the test transaction.
    var principal = access.admit(user("admin", "race", true));
    var start = new CyclicBarrier(2);
    var email = UUID.randomUUID() + "@example.test";
    Callable<Integer> submit =
        () -> {
          start.await(5, TimeUnit.SECONDS);
          return mvc.perform(
                  post(TEAM)
                      .with(oidcLogin().oidcUser(principal))
                      .with(csrf())
                      .contentType("application/json")
                      .content("{\"email\":\"" + email + "\"}"))
              .andReturn()
              .getResponse()
              .getStatus();
        };
    try (var workers = Executors.newFixedThreadPool(2)) {
      var first = workers.submit(submit);
      var second = workers.submit(submit);
      assertThat(List.of(first.get(), second.get())).containsExactlyInAnyOrder(201, 409);
    } finally {
      db.update("update membership set issuer=null, subject=null where subject='race'");
      db.update("delete from membership where email=?", email);
    }
  }

  @Test
  void protectsSelfAndBootstrapAndKeepsOldSessionsRevokedAcrossReadmission() throws Exception {
    var admin = signIn(sessions, user("admin", "1", true));
    var both = user("both", "2", true);
    var first = signIn(sessions, both);
    var idle = signIn(sessions, both);
    var oldId = activeId("both");
    String target = TEAM + "/" + oldId;
    mvc.perform(delete(target).cookie(first).with(csrf())).andExpect(status().isConflict());
    mvc.perform(delete(TEAM + "/" + activeId("admin")).cookie(first).with(csrf()))
        .andExpect(status().isConflict());
    mvc.perform(delete(target).cookie(admin).with(csrf())).andExpect(status().isNoContent());
    mvc.perform(get("/api/v1/me").cookie(first))
        .andExpect(status().isUnauthorized())
        .andExpect(cookie().maxAge("SESSION", 0));
    assertThatThrownBy(() -> access.admit(both)).isInstanceOf(OAuth2AuthenticationException.class);
    mvc.perform(add(admin, "{\"email\":\"both@example.test\"}")).andExpect(status().isCreated());
    var fresh = signIn(sessions, both);
    assertThat(activeId("both")).isNotEqualTo(oldId);
    mvc.perform(get(TEAM).cookie(idle)).andExpect(status().isUnauthorized());
    mvc.perform(delete(target).cookie(admin).with(csrf())).andExpect(status().isNotFound());
    mvc.perform(get("/api/v1/me").cookie(fresh))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.administrator").value(false))
        .andExpect(jsonPath("$.analyst").value(true));
  }
}
