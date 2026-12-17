package com.meetmehta.insightflow.analytics.internal;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = "ANALYTICS_URL=jdbc:postgresql://127.0.0.1:1/analytics")
@AutoConfigureMockMvc
class SchemaAccessTest {
  private static final String PATH = "/api/v1/admin/schema";
  @Autowired MockMvc mvc;
  @Autowired SchemaService service;

  @Test
  void anonymousCannotInspect() throws Exception {
    mvc.perform(get(PATH)).andExpect(status().isUnauthorized());
  }

  @Test
  @WithMockUser(roles = "ANALYST")
  void analystCannotAdministerEvenWithCsrf() throws Exception {
    assertThatThrownBy(service::refresh).isInstanceOf(AccessDeniedException.class);
    mvc.perform(get(PATH).with(user("test").roles("ANALYST"))).andExpect(status().isForbidden());
    mvc.perform(post(PATH + "/refresh").with(user("test").roles("ANALYST")).with(csrf()))
        .andExpect(status().isForbidden());
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void adminNeedsCsrfAndSeparatePlanningRole() throws Exception {
    assertThatThrownBy(service::forPlanning).isInstanceOf(AccessDeniedException.class);
    mvc.perform(post(PATH + "/refresh").with(user("test").roles("ADMIN")))
        .andExpect(status().isForbidden());
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void outageLeavesHealthAndLoginAvailable() throws Exception {
    mvc.perform(get(PATH).with(user("test").roles("ADMIN")))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.detail").value("Request could not be completed."));
    mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    mvc.perform(get("/api/login/keycloak")).andExpect(status().is3xxRedirection());
  }
}
