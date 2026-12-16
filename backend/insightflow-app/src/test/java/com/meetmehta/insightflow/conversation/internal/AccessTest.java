package com.meetmehta.insightflow.conversation.internal;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@SpringBootTest
@AutoConfigureMockMvc
class AccessTest {
  @Autowired MockMvc mvc;
  @Autowired Conversations service;

  private RequestPostProcessor analyst(int index) {
    return oidcLogin()
        .idToken(
            t ->
                t.issuer("http://127.0.0.1:8180/realms/insightflow")
                    .subject("a7335249-6be5-4081-bcee-98ce30f2d20" + index)
                    .claim("preferred_username", "analyst"))
        .authorities(new SimpleGrantedAuthority("ROLE_ANALYST"));
  }

  @Test
  void anonymousAndLogin() throws Exception {
    var result =
        mvc.perform(get("/api/v1/me"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"))
            .andReturn();
    jsonPath("$.requestId").value(result.getResponse().getHeader("X-Request-Id")).match(result);
    var login =
        mvc.perform(get("/api/login/keycloak")).andExpect(status().is3xxRedirection()).andReturn();
    assertThat(login.getResponse().getRedirectedUrl())
        .contains("code_challenge_method=S256", "state=", "nonce=")
        .doesNotContain("client_secret");
  }

  @Test
  void profileAndLogout() throws Exception {
    mvc.perform(get("/api/v1/me").with(analyst(0)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.username").value("analyst"))
        .andExpect(jsonPath("$.roles[0]").value("ANALYST"))
        .andExpect(jsonPath("$.csrf").isNotEmpty())
        .andExpect(jsonPath("$.idToken").doesNotExist());
    mvc.perform(post("/api/logout").with(analyst(0))).andExpect(status().isForbidden());
    var result =
        mvc.perform(post("/api/logout").with(analyst(0)).with(csrf()))
            .andExpect(status().is3xxRedirection())
            .andExpect(cookie().maxAge("JSESSIONID", 0))
            .andReturn();
    assertThat(result.getRequest().getSession(false)).isNull();
    assertThat(result.getResponse().getRedirectedUrl())
        .contains("openid-connect/logout")
        .doesNotContain("id_token");
  }

  @Test
  void ownerOnly() throws Exception {
    String base = "/api/v1/conversations";
    mvc.perform(get(base).with(analyst(0)))
        .andExpect(jsonPath("$.length()").value(1))
        .andExpect(jsonPath("$[0].id").value("101"));
    mvc.perform(get(base + "/101").with(analyst(0))).andExpect(status().isOk());
    for (String id : new String[] {"101", "999"}) {
      mvc.perform(get(base + "/" + id).with(analyst(1)))
          .andExpect(status().isNotFound())
          .andExpect(jsonPath("$.errorCode").value("NOT_FOUND"))
          .andExpect(jsonPath("$.detail").value("Resource not found."));
    }
    mvc.perform(
            get(base + "/101")
                .with(
                    oidcLogin()
                        .idToken(
                            t ->
                                t.issuer("https://other.example")
                                    .subject("a7335249-6be5-4081-bcee-98ce30f2d200"))
                        .authorities(
                            new SimpleGrantedAuthority("ROLE_ANALYST"),
                            new SimpleGrantedAuthority("ROLE_ADMIN"))))
        .andExpect(status().isNotFound());
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void adminCannotRead() throws Exception {
    assertThatThrownBy(() -> service.read("101")).isInstanceOf(AccessDeniedException.class);
    mvc.perform(get("/api/v1/admin/summary").with(user("admin").roles("ADMIN")))
        .andExpect(status().isOk());
    mvc.perform(get("/api/v1/conversations").with(user("admin").roles("ADMIN")))
        .andExpect(status().isForbidden());
  }

  @Test
  void analystCannotAdminister() throws Exception {
    mvc.perform(get("/api/v1/admin/summary").with(analyst(0)))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.errorCode").value("FORBIDDEN"));
  }
}
