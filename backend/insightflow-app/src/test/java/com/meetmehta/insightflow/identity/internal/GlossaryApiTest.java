package com.meetmehta.insightflow.identity.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.meetmehta.insightflow.DatabaseTest;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.*;
import tools.jackson.databind.*;

class GlossaryApiTest extends DatabaseTest {
  static final String PATH = "/api/v1/glossary";
  @Autowired MockMvc mvc;
  @Autowired TeamAccess access;
  @Autowired JdbcTemplate db;
  @Autowired ObjectMapper json;

  @Value("${identity.issuer}")
  String issuer;

  @Value("${identity.administrator-subject}")
  String adminSubject;

  RequestPostProcessor alice, bob;

  RequestPostProcessor login(String name) {
    var token =
        OidcIdToken.withTokenValue("test")
            .issuer(issuer)
            .subject(name.equals("admin") ? adminSubject : name)
            .claim("email", name + "@example.test")
            .build();
    return oidcLogin().oidcUser(access.admit(new DefaultOidcUser(List.of(), token)));
  }

  @BeforeEach
  void prepare() {
    alice = login("glossary-a");
    bob = login("glossary-b");
  }

  @AfterEach
  void cleanup() {
    db.update("delete from glossary_term");
    db.update("delete from membership where subject in ('glossary-a','glossary-b')");
  }

  MockHttpServletRequestBuilder create(String name) {
    return post(PATH)
        .with(csrf())
        .contentType("application/json")
        .content(json.writeValueAsString(Map.of("term", name, "definition", " Spend 50% ")));
  }

  MockHttpServletRequestBuilder edit(String path, String name) {
    return put(path)
        .with(csrf())
        .contentType("application/json")
        .content(
            json.writeValueAsString(Map.of("term", name, "definition", "Revised", "version", 0)));
  }

  JsonNode body(ResultActions result) throws Exception {
    return json.readTree(result.andReturn().getResponse().getContentAsByteArray());
  }

  @Test
  void sharesLiteralSearchAndPreservesAttributionAfterRemoval() throws Exception {
    var entry =
        body(
            mvc.perform(create(" Premium ").with(alice))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.changedAt").isNotEmpty()));
    String path = PATH + "/" + entry.get("id").asString();
    String alias = entry.get("editor").asString();
    assertThat(alias).matches("Analyst [0-9]+");
    mvc.perform(get(PATH).with(alice)).andExpect(jsonPath("$.alias").value(alias));
    mvc.perform(get(PATH).param("q", "sPEND 50%").with(bob))
        .andExpect(jsonPath("$.entries[0].term").value("Premium"))
        .andExpect(jsonPath("$.entries[0].definition").value("Spend 50%"));
    mvc.perform(get(PATH).param("q", "_").with(bob)).andExpect(jsonPath("$.entries").isEmpty());
    var updated =
        body(
            mvc.perform(edit(path, "VIP").with(bob))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1)));
    assertThat(updated.get("editor").asString()).isNotEqualTo(alias);
    db.update("update membership set active=false where subject='glossary-b'");
    mvc.perform(get(PATH).with(bob)).andExpect(status().isUnauthorized());
    mvc.perform(create("Other").with(bob)).andExpect(status().isUnauthorized());
    assertThat(body(mvc.perform(get(path).with(alice)))).isEqualTo(updated);
    mvc.perform(edit(path, "Lost").with(alice))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.errorCode").value("STALE"));
    mvc.perform(delete(path + "?version=0").with(alice).with(csrf()))
        .andExpect(status().isConflict());
    mvc.perform(delete(path + "?version=1").with(alice).with(csrf()))
        .andExpect(status().isNoContent());
    mvc.perform(create("VIP").with(alice)).andExpect(status().isCreated());
    mvc.perform(edit(path, "Lost").with(alice)).andExpect(status().isNotFound());
  }

  @Test
  void checksRolesCsrfAndInput() throws Exception {
    var admin = login("admin");
    mvc.perform(get(PATH)).andExpect(status().isUnauthorized());
    mvc.perform(create("New")).andExpect(status().isUnauthorized());
    mvc.perform(get(PATH).with(admin)).andExpect(status().isForbidden());
    mvc.perform(create("New").with(admin)).andExpect(status().isForbidden());
    mvc.perform(delete(PATH + "/" + UUID.randomUUID() + "?version=0").with(alice))
        .andExpect(status().isForbidden());
    mvc.perform(create("  ").with(alice)).andExpect(status().isBadRequest());
    mvc.perform(create("a".repeat(161)).with(alice)).andExpect(status().isBadRequest());
    mvc.perform(
            put(PATH + "/" + UUID.randomUUID())
                .with(csrf())
                .with(alice)
                .contentType("application/json")
                .content("{\"term\":\"A\",\"definition\":\"B\"}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void rejectsConflictingRenamesAndPaginatesAlphabetically() throws Exception {
    for (int i = 20; i >= 0; i--)
      mvc.perform(create("Item %02d".formatted(i)).with(alice)).andExpect(status().isCreated());
    mvc.perform(get(PATH).with(bob))
        .andExpect(jsonPath("$.hasNext").value(true))
        .andExpect(jsonPath("$.entries[0].term").value("Item 00"));
    var last =
        body(
            mvc.perform(get(PATH + "?page=1").with(bob))
                .andExpect(jsonPath("$.hasNext").value(false))
                .andExpect(jsonPath("$.entries[0].term").value("Item 20")));
    String path = PATH + "/" + last.get("entries").get(0).get("id").asString();
    mvc.perform(edit(path, " ITEM 00 ").with(bob))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.errorCode").value("DUPLICATE"));
  }

  @Test
  void onlyOneConcurrentCreateAndOneEditPerVersionSucceed() throws Exception {
    race(create("AOV"), create(" aov "), 201);
    String path =
        PATH
            + "/"
            + body(mvc.perform(get(PATH).with(alice))).get("entries").get(0).get("id").asString();
    race(edit(path, "First"), edit(path, "Second"), 200);
    mvc.perform(get(path).with(alice)).andExpect(jsonPath("$.version").value(1));
  }

  void race(MockHttpServletRequestBuilder first, MockHttpServletRequestBuilder second, int success)
      throws Exception {
    var start = new CyclicBarrier(2);
    try (var pool = Executors.newFixedThreadPool(2)) {
      var results =
          pool.invokeAll(
              List.<Callable<Integer>>of(
                  () -> send(start, first.with(alice)), () -> send(start, second.with(bob))));
      assertThat(List.of(results.get(0).get(), results.get(1).get()))
          .containsExactlyInAnyOrder(success, 409);
    }
  }

  int send(CyclicBarrier start, MockHttpServletRequestBuilder request) throws Exception {
    start.await(10, TimeUnit.SECONDS);
    return mvc.perform(request).andReturn().getResponse().getStatus();
  }
}
