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
import org.springframework.beans.factory.annotation.Value;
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
import org.springframework.transaction.annotation.Propagation;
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
    var admin = user("admin", adminSubject, true);
    admin = access.admit(admin);
    mvc.perform(get("/api/v1/test/analysis").with(oidcLogin().oidcUser(admin)))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.errorCode").value("FORBIDDEN"));
  }

  @Value("${identity.issuer}")
  String issuer;

  @Value("${identity.administrator-subject}")
  String adminSubject;

  @Autowired MockMvc mvc;
  @Autowired TeamAccess access;
  @Autowired Memberships memberships;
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
            .issuer(issuer)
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
    var user = user(name, name.equals("admin") ? adminSubject : name, false);
    if (name.equals("both")) {
      access.admit(user);
      entities.clear();
      db.update("update membership set administrator=true where subject='both'");
    }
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
  void rejectsEmailCollisionsAndBootstrapRebinding() {
    access.admit(user("visitor", "one", false));
    assertThatThrownBy(() -> access.admit(user("VISITOR", "two", false)))
        .isInstanceOf(OAuth2AuthenticationException.class);
    assertThatThrownBy(() -> access.admit(user("admin", "other", true)))
        .isInstanceOf(OAuth2AuthenticationException.class);
    assertThatThrownBy(() -> access.admit(user("other", adminSubject, false)))
        .isInstanceOf(OAuth2AuthenticationException.class);
  }

  @Test
  void bootstrapCannotBeReassignedByConfiguration() {
    assertThatThrownBy(() -> new TeamAccess(memberships, issuer, "admin@example.test", "other"))
        .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> new TeamAccess(memberships, issuer, "admin@example.test", ""))
        .isInstanceOf(IllegalStateException.class);
    assertThat(access.admit(user("admin", adminSubject, true))).isNotNull();
  }

  @Test
  void unusedDemoAdmissionCannotPassOnAdminRights() throws Exception {
    var cookie = signIn(sessions, user("both", "visitor", false));
    mvc.perform(get("/api/v1/me").cookie(cookie))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.analyst").value(true))
        .andExpect(jsonPath("$.administrator").value(false));
    assertThat(
            db.queryForObject(
                "select count(*) from membership where not active and email='both@example.test' and subject is null",
                Integer.class))
        .isOne();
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
    var cookie = signIn(sessions, user("admin", adminSubject, true));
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
    var admin = access.admit(user("admin", adminSubject, true));
    db.execute("alter table membership rename to unavailable");
    mvc.perform(get("/api/v1/me").with(oidcLogin().oidcUser(admin)))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.errorCode").value("SERVICE_UNAVAILABLE"));
  }

  private static final String TEAM = "/api/v1/team";

  private UUID activeId(String name) {
    return db.queryForObject(
        "select id from membership where active and email=?", UUID.class, name + "@example.test");
  }

  @Test
  void protectsTeamEndpointsAndDisablesManualAdmission() throws Exception {
    var visitor = signIn(sessions, user("visitor", "a", false));
    var admin = signIn(sessions, user("admin", adminSubject, true));
    String target = TEAM + "/" + activeId("visitor");
    mvc.perform(get(TEAM)).andExpect(status().isUnauthorized());
    mvc.perform(get(TEAM).cookie(visitor)).andExpect(status().isForbidden());
    mvc.perform(put(target + "/admin").cookie(visitor).with(csrf()))
        .andExpect(status().isForbidden());
    mvc.perform(delete(target + "/admin").cookie(visitor).with(csrf()))
        .andExpect(status().isForbidden());
    mvc.perform(delete(target).cookie(visitor).with(csrf())).andExpect(status().isForbidden());
    mvc.perform(put(target + "/admin").cookie(admin)).andExpect(status().isForbidden());
    mvc.perform(delete(target + "/admin").cookie(admin)).andExpect(status().isForbidden());
    mvc.perform(delete(target).cookie(admin)).andExpect(status().isForbidden());
    mvc.perform(post(TEAM).cookie(admin).with(csrf())).andExpect(status().isMethodNotAllowed());
    mvc.perform(get(TEAM).with(oidcLogin().oidcUser(user("admin", adminSubject, true))))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void promotesAndDemotesWithoutChangingAnalystOwnershipOrExposingBootstrap() throws Exception {
    var admin = signIn(sessions, user("admin", adminSubject, true));
    var alice = signIn(sessions, user("alice", "alice", false));
    var bob = signIn(sessions, user("bob", "bob", false));
    String hidden = TEAM + "/" + activeId("admin");
    String first = TEAM + "/" + activeId("alice");
    var id = activeId("bob");
    String second = TEAM + "/" + id + "/admin";
    mvc.perform(get(TEAM).cookie(admin))
        .andExpect(jsonPath("$.length()").value(2))
        .andExpect(jsonPath("$[0].email").value("alice@example.test"))
        .andExpect(jsonPath("$[1].email").value("bob@example.test"))
        .andExpect(jsonPath("$[0].subject").doesNotExist());
    for (int i = 0; i < 2; i++)
      mvc.perform(put(first + "/admin").cookie(admin).with(csrf()))
          .andExpect(status().isNoContent());
    mvc.perform(get(TEAM).cookie(alice))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(2))
        .andExpect(jsonPath("$[0].self").value(true));
    mvc.perform(delete(first).cookie(alice).with(csrf())).andExpect(status().isConflict());
    mvc.perform(delete(first + "/admin").cookie(alice).with(csrf()))
        .andExpect(status().isConflict());
    mvc.perform(delete(hidden).cookie(alice).with(csrf())).andExpect(status().isNotFound());
    mvc.perform(delete(hidden + "/admin").cookie(alice).with(csrf()))
        .andExpect(status().isNotFound());
    mvc.perform(put(hidden + "/admin").cookie(alice).with(csrf())).andExpect(status().isNotFound());
    mvc.perform(put(second).cookie(alice).with(csrf())).andExpect(status().isNoContent());
    mvc.perform(get(TEAM).cookie(bob)).andExpect(status().isOk());
    for (int i = 0; i < 2; i++)
      mvc.perform(delete(second).cookie(alice).with(csrf())).andExpect(status().isNoContent());
    mvc.perform(get(TEAM).cookie(bob)).andExpect(status().isForbidden());
    mvc.perform(get("/api/v1/test/analysis").cookie(bob))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$").value(id.toString()));
  }

  @Test
  void removalSurvivesLoginAndStalePromotion() throws Exception {
    var admin = signIn(sessions, user("admin", adminSubject, true));
    var account = user("visitor", "visitor", false);
    var first = signIn(sessions, account);
    var idle = signIn(sessions, account);
    String path = TEAM + "/" + activeId("visitor");
    mvc.perform(put(path + "/admin").cookie(admin).with(csrf())).andExpect(status().isNoContent());
    mvc.perform(delete(path).cookie(admin).with(csrf())).andExpect(status().isNoContent());
    mvc.perform(get("/api/v1/me").cookie(first))
        .andExpect(status().isUnauthorized())
        .andExpect(cookie().maxAge("SESSION", 0));
    mvc.perform(put(path + "/admin").cookie(admin).with(csrf())).andExpect(status().isNotFound());
    mvc.perform(get(TEAM).cookie(idle)).andExpect(status().isUnauthorized());
    assertThatThrownBy(() -> access.admit(account))
        .isInstanceOf(OAuth2AuthenticationException.class);
  }

  @Test
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  void simultaneousFirstLoginsCreateOneMembership() throws Exception {
    String subject = UUID.randomUUID().toString();
    var start = new CyclicBarrier(2);
    Callable<OidcUser> login =
        () -> {
          start.await(5, TimeUnit.SECONDS);
          return access.admit(user(subject, subject, false));
        };
    try (var workers = Executors.newFixedThreadPool(2)) {
      var first = workers.submit(login);
      var second = workers.submit(login);
      assertThat(first.get()).isNotNull();
      assertThat(second.get()).isNotNull();
      assertThat(
              db.queryForObject(
                  "select count(*) from membership where subject=?", Integer.class, subject))
          .isOne();
    } finally {
      db.update("delete from membership where subject=?", subject);
    }
  }

  @Test
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  void removalWinsAgainstConcurrentPromotion() throws Exception {
    String subject = UUID.randomUUID().toString();
    var visitor = user(subject, subject, false);
    var admin = access.admit(user("admin", adminSubject, true));
    var start = new CyclicBarrier(2);
    try (var workers = Executors.newFixedThreadPool(2)) {
      access.admit(visitor);
      String path = TEAM + "/" + activeId(subject);
      var promotion =
          workers.submit(
              () -> {
                start.await(5, TimeUnit.SECONDS);
                return mvc.perform(
                        put(path + "/admin").with(oidcLogin().oidcUser(admin)).with(csrf()))
                    .andReturn()
                    .getResponse()
                    .getStatus();
              });
      start.await(5, TimeUnit.SECONDS);
      mvc.perform(delete(path).with(oidcLogin().oidcUser(admin)).with(csrf()))
          .andExpect(status().isNoContent());
      assertThat(promotion.get()).isIn(204, 404);
      assertThatThrownBy(() -> access.admit(visitor))
          .isInstanceOf(OAuth2AuthenticationException.class);
    } finally {
      db.update("delete from membership where subject=?", subject);
    }
  }
}
