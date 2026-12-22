package com.meetmehta.insightflow.identity.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.meetmehta.insightflow.DatabaseTest;
import com.meetmehta.insightflow.model.api.ModelGateway;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Transactional
class QuestionApiTest extends DatabaseTest {
  static final String PATH = "/api/v1/questions";
  static final String LATEST =
      """
 {"type":"SQL","sql":"SELECT id, placed_at FROM public.orders ORDER BY placed_at DESC, id DESC LIMIT ?",
 "parameters":[{"type":"INTEGER","value":5}],"assumptions":["Placement time"]}
 """;
  @Autowired TeamAccess access;
  @Autowired jakarta.persistence.EntityManager entities;

  @Autowired
  @Qualifier("analyticsPool")
  com.zaxxer.hikari.HikariDataSource analytics;

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate db;
  @Autowired ObjectMapper json;
  @MockitoBean ModelGateway gateway;

  @Value("${identity.issuer}")
  String issuer;

  @Value("${identity.administrator-subject}")
  String adminSubject;

  RequestPostProcessor owner;

  private RequestPostProcessor login(String name, String subject) {
    var token =
        OidcIdToken.withTokenValue("test")
            .issuer(issuer)
            .subject(subject)
            .claim("email", name + "@example.test")
            .build();
    return oidcLogin().oidcUser(access.admit(new DefaultOidcUser(List.of(), token)));
  }

  @BeforeEach
  void prepare() {
    owner = login("alice", "alice");
  }

  private void reply(String response) {
    doAnswer(
            call -> {
              ModelGateway.Prompt<?> prompt = call.getArgument(0);
              return new ModelGateway.Success<>(json.readValue(response, prompt.type()), null);
            })
        .when(gateway)
        .generate(any(), anyString());
  }

  private ResultActions ask() throws Exception {
    return mvc.perform(
        post(PATH)
            .with(owner)
            .with(csrf())
            .contentType("application/json")
            .content("{\"question\":\"Latest five orders\"}"));
  }

  @Test
  void replacesOnlyTheOwnersAnswerAndDeletesItOnRetirement() throws Exception {
    reply(LATEST);
    String body =
        ask()
            .andExpect(status().isOk())
            .andExpect(
                header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
            .andExpect(
                jsonPath(
                    "$.rows[*][0]", org.hamcrest.Matchers.contains("14", "13", "15", "12", "11")))
            .andExpect(jsonPath("$.parameters.length()").value(1))
            .andExpect(jsonPath("$.parameters[0].type").value("INTEGER"))
            .andExpect(jsonPath("$.parameters[0].value").value("5"))
            .andExpect(
                jsonPath("$.sql")
                    .value(
                        org.hamcrest.Matchers.endsWith("ORDER BY placed_at DESC, id DESC LIMIT ?")))
            .andReturn()
            .getResponse()
            .getContentAsString();
    String url = PATH + "/" + json.readTree(body).path("id").asString();
    mvc.perform(get(url).with(owner)).andExpect(status().isOk()).andExpect(content().json(body));
    var other = login("bob", "bob");
    db.update("update membership set administrator=true where subject='bob'");
    entities.clear();
    mvc.perform(get(url).with(other)).andExpect(status().isNotFound());
    mvc.perform(get(PATH + "/" + UUID.randomUUID()).with(owner)).andExpect(status().isNotFound());
    ask().andExpect(status().isOk());
    mvc.perform(get(url).with(owner)).andExpect(status().isNotFound());
    db.update("update membership set active=false where subject='alice'");
    entities.clear();
    assertThat(db.queryForObject("select count(*) from current_answer", Integer.class)).isZero();
    ask().andExpect(status().isUnauthorized());
  }

  @Test
  void stopsBeforeModelForInvalidOrUnauthorizedRequests() throws Exception {
    mvc.perform(get(PATH + "/" + UUID.randomUUID())).andExpect(status().isUnauthorized());
    mvc.perform(post(PATH).with(owner).contentType("application/json").content("{}"))
        .andExpect(status().isForbidden());
    mvc.perform(
            post(PATH)
                .with(login("admin", adminSubject))
                .with(csrf())
                .contentType("application/json")
                .content("{\"question\":\"sample\"}"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.errorCode").value("FORBIDDEN"));
    for (String body :
        List.of("{\"question\":\" \"}", "{\"question\":\"sample\",\"sql\":\"SELECT 1\"}"))
      mvc.perform(post(PATH).with(owner).with(csrf()).contentType("application/json").content(body))
          .andExpect(status().isBadRequest());
    verifyNoInteractions(gateway);
  }

  @Test
  void keepsPreviousAnswerOnClarificationDenialAndProviderFailure() throws Exception {
    reply(LATEST);
    var saved = ask().andReturn().getResponse().getContentAsString();
    reply(
        """
 {"type":"CLARIFICATION","question":"Units or orders?"}
 """);
    ask()
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.clarification").value("Units or orders?"))
        .andExpect(jsonPath("$.rows").doesNotExist());
    reply(
        """
 {"type":"SQL","sql":"DELETE FROM public.orders","parameters":[],"assumptions":[]}
 """);
    ask()
        .andExpect(status().is(422))
        .andExpect(jsonPath("$.requestId").exists())
        .andExpect(
            content()
                .string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("DELETE"))));
    doReturn(new ModelGateway.Failure<>(ModelGateway.Reason.TIMEOUT, null))
        .when(gateway)
        .generate(any(), anyString());
    ask().andExpect(status().isBadGateway());
    mvc.perform(get(PATH + "/" + json.readTree(saved).path("id").asString()).with(owner))
        .andExpect(content().json(saved));
  }

  @Test
  void discoversAddedColumnAndDistinguishesFullFromTruncated() throws Exception {
    try (var connection =
            java.sql.DriverManager.getConnection(
                analytics.getJdbcUrl(), "insightflow", "test-admin");
        var admin = connection.createStatement()) {
      admin.execute("SET ROLE analytics_owner");
      admin.execute(
          "CREATE TABLE workspace_sample AS SELECT i AS id FROM generate_series(1,10001) i");
      try {
        String projection =
            """
 {"type":"SQL","sql":"SELECT new_value FROM public.workspace_sample WHERE id <= ? ORDER BY id",
 "parameters":[{"type":"INTEGER","value":10000}],"assumptions":[]}
 """;
        admin.execute(
            "ALTER TABLE workspace_sample ADD COLUMN new_value numeric DEFAULT 9007199254740993.01");
        reply(projection);
        ask()
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.truncated").value(false))
            .andExpect(jsonPath("$.rows[9999][0]").value("9007199254740993.01"));
        verify(gateway).generate(any(), contains("new_value"));
        reply(projection.replace("10000", "10001"));
        ask()
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.truncated").value(true))
            .andExpect(jsonPath("$.rows.length()").value(10000));
        admin.execute("ALTER TABLE workspace_sample DROP COLUMN new_value");
        ask().andExpect(status().is(422));
      } finally {
        admin.execute("DROP TABLE workspace_sample");
      }
    }
  }
}
