package com.meetmehta.insightflow.conversation.internal;

import com.meetmehta.insightflow.identity.api.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
@PreAuthorize("hasRole('ANALYST')")
class Conversations {
  private final CurrentUser user;
  private final Map<UserKey, ConversationSummary> samples;

  Conversations(CurrentUser user, @Value("${ISSUER_BASE:http://127.0.0.1:8180}") String base) {
    this.user = user;
    String issuer = base + "/realms/insightflow";
    samples =
        Map.of(
            new UserKey(issuer, "a7335249-6be5-4081-bcee-98ce30f2d200"),
            new ConversationSummary("101", "Monthly revenue in Maharashtra"),
            new UserKey(issuer, "a7335249-6be5-4081-bcee-98ce30f2d201"),
            new ConversationSummary("102", "Returns by category"));
  }

  public List<ConversationSummary> list() {
    return Optional.ofNullable(samples.get(user.key())).stream().toList();
  }

  public ConversationSummary read(String id) {
    return list().stream()
        .filter(item -> item.id().equals(id))
        .findFirst()
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
  }
}
