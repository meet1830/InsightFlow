package com.meetmehta.insightflow.identity.internal;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.security.oauth2.client.registration.*;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.web.util.UriComponentsBuilder;

@Configuration(proxyBeanMethods = false)
class KeycloakClientConfig {
  private final String app;
  private final String issuer;

  KeycloakClientConfig(
      @Value("${identity.app-url}") String app, @Value("${identity.issuer}") String issuer) {
    this.app = app;
    this.issuer = issuer;
  }

  // Browsers use the public issuer. Containers reach Keycloak via its internal address.
  @Bean
  ClientRegistrationRepository clients(
      @Value("${BFF_SECRET}") String secret,
      @Value("${PROVIDER_BASE:http://127.0.0.1:8180}") String provider) {
    String internal = provider + "/realms/insightflow/protocol/openid-connect/";
    return new InMemoryClientRegistrationRepository(
        ClientRegistration.withRegistrationId("keycloak")
            .clientId("insightflow")
            .clientSecret(secret)
            .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
            .scope("openid", "profile")
            .issuerUri(issuer)
            .authorizationUri(issuer + "/protocol/openid-connect/auth")
            .redirectUri(app + "/api/callback/keycloak")
            .tokenUri(internal + "token")
            .jwkSetUri(internal + "certs")
            .clientSettings(
                ClientRegistration.ClientSettings.builder().requireProofKey(true).build())
            .build());
  }

  String successUrl() {
    return app + "/";
  }

  String failureUrl() {
    return app + "/?login=failed";
  }

  String logoutUrl() {
    return UriComponentsBuilder.fromUriString(issuer + "/protocol/openid-connect/logout")
        .queryParam("client_id", "insightflow")
        .queryParam("post_logout_redirect_uri", "{return}")
        .encode()
        .buildAndExpand(app + "/")
        .toUriString();
  }
}
