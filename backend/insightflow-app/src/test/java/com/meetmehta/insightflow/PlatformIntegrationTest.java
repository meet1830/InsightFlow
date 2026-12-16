package com.meetmehta.insightflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@Import(PlatformIntegrationTest.FailingEndpoint.class)
@SpringBootTest
@AutoConfigureMockMvc
class PlatformIntegrationTest {
  @Autowired MockMvc mvc;
  @Autowired MeterRegistry meters;

  @RestController
  static class FailingEndpoint {
    @GetMapping("/api/test/failure")
    String fail() {
      throw new IllegalStateException("private diagnostics");
    }
  }

  @Test
  void unexpectedFailuresPreserveRequestIdAndHideDetails() throws Exception {
    var result =
        mvc.perform(get("/api/test/failure").with(user("analyst")))
            .andExpect(status().isInternalServerError())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.errorCode").value("INTERNAL_SERVER_ERROR"))
            .andReturn();
    var response = result.getResponse();
    assertThat(response.getContentAsString()).doesNotContain("private diagnostics");
    assertThat(response.getHeader("X-Request-Id")).isNotBlank();
    jsonPath("$.requestId").value(response.getHeader("X-Request-Id")).match(result);
  }

  @Test
  void healthEndpointExposesOnlyApplicationStatus() throws Exception {
    mvc.perform(get("/actuator/health"))
        .andExpect(status().isOk())
        .andExpect(content().string("{\"status\":\"UP\"}"));
    assertThat(meters.find("http.server.requests").timers()).anyMatch(timer -> timer.count() > 0);
  }

  @Test
  void rejectsMissingAndPrivateRoutes() throws Exception {
    for (String path : new String[] {"/api/missing", "/actuator/env", "/actuator/metrics"}) {
      var result =
          mvc.perform(get(path).header("X-Request-Id", "untrusted"))
              .andExpect(status().isNotFound())
              .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
              .andExpect(jsonPath("$.errorCode").value("NOT_FOUND"))
              .andExpect(jsonPath("$.trace").doesNotExist())
              .andReturn();
      String id = result.getResponse().getHeader("X-Request-Id");
      assertThat(id).isNotBlank().isNotEqualTo("untrusted");
      jsonPath("$.requestId").value(id).match(result);
    }
  }
}
