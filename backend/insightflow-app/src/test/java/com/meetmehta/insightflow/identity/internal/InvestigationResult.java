package com.meetmehta.insightflow.identity.internal;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.ObjectMapper;

class InvestigationResult {
  static ResultActions await(
      MockMvc mvc, ObjectMapper json, ResultActions submission, RequestPostProcessor user)
      throws Exception {
    var response = submission.andReturn().getResponse();
    if (response.getStatus() >= 400) return submission;
    submission
        .andExpect(status().isAccepted())
        .andExpect(jsonPath("$.progress.state").value("QUEUED"));
    var body = json.readTree(response.getContentAsString());
    var deadline = System.nanoTime() + java.time.Duration.ofSeconds(95).toNanos();
    while (System.nanoTime() < deadline) {
      var result =
          mvc.perform(
                  get("/api/v1/questions/" + body.path("id").asString())
                      .param("version", body.path("version").asString())
                      .with(user))
              .andExpect(status().isOk());
      if (!json.readTree(result.andReturn().getResponse().getContentAsString())
          .path("type")
          .asString()
          .equals("UNCONFIRMED")) return result;
      Thread.sleep(25);
    }
    throw new AssertionError("Investigation did not finish");
  }
}
