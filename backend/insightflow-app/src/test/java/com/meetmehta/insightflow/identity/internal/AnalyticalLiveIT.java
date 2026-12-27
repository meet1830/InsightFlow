package com.meetmehta.insightflow.identity.internal;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.meetmehta.insightflow.DatabaseTest;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.*;
import tools.jackson.databind.ObjectMapper;

// Explicit -Dtest=AnalyticalLiveIT only. Uses the synthetic Testcontainers database.
@TestPropertySource(properties = "model.enabled=true")
@EnabledIfEnvironmentVariable(named = "GEMINI_API_KEY", matches = ".+")
class AnalyticalLiveIT extends DatabaseTest {
  @org.junit.jupiter.api.AfterEach
  void resetFixtures() {
    db.update("DELETE FROM answer_history");
    db.update("DELETE FROM conversation");
    db.update("DELETE FROM glossary_term");
    db.update("DELETE FROM membership WHERE bootstrap IS NULL");
  }

  private ResultActions completed(
      ResultActions submission,
      org.springframework.test.web.servlet.request.RequestPostProcessor user)
      throws Exception {
    return InvestigationResult.await(mvc, json, submission, user);
  }

  @Autowired TeamAccess access;
  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate db;
  @Autowired ObjectMapper json;

  @Value("${identity.issuer}")
  String issuer;

  private ResultActions ask(String question) throws Exception {
    var token =
        OidcIdToken.withTokenValue("test")
            .issuer(issuer)
            .subject("alice")
            .claim("email", "alice@example.test")
            .build();
    var owner = oidcLogin().oidcUser(access.admit(new DefaultOidcUser(List.of(), token)));
    return completed(
            mvc.perform(
                post("/api/v1/questions")
                    .with(owner)
                    .with(csrf())
                    .contentType("application/json")
                    .content(json.writeValueAsString(Map.of("question", question)))),
            owner)
        .andExpect(status().isOk());
  }

  @Test
  void mapsSuccessfulPayments() throws Exception {
    ask("Give successful payments")
        .andExpect(jsonPath("$.type").value("TABLE"))
        .andExpect(jsonPath("$.rows.length()").value(10000));
  }

  @Test
  void listsLatestOrders() throws Exception {
    ask("Show the latest five order IDs ordered by placement time and then ID, both descending.")
        .andExpect(
            jsonPath(
                "$.rows[*][0]",
                org.hamcrest.Matchers.contains("6993", "6943", "16476", "22972", "12460")));
  }

  @Test
  void groupsMonthlyRevenueWithGlossary() throws Exception {
    String definition =
        "Captured payments less settled refunds per completed order, attributed to order date in Asia/Kolkata, in INR.";
    db.update(
        "INSERT INTO glossary_term (id, term, definition, editor, changed_at, version) VALUES (?, ?, ?, 'Analyst 999', now(), 0)",
        UUID.randomUUID(),
        "Net revenue",
        definition);
    ask("Show monthly net revenue in Maharashtra for June through November in both 2025 and 2026.")
        .andExpect(jsonPath("$.definitions[0].definition").value(definition))
        .andExpect(jsonPath("$.rows.length()").value(12));
  }
}
