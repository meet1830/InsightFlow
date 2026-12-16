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
class ConversationService {
  private final CurrentUser user;
  private final Map<UserKey, ConversationSummary> samples;

  ConversationService(CurrentUser user, @Value("${identity.issuer}") String issuer) {
    this.user = user;
    samples =
        Map.of(
            new UserKey(issuer, "a7335249-6be5-4081-bcee-98ce30f2d200"),
            new ConversationSummary("101", "Monthly revenue in Maharashtra"),
            new UserKey(issuer, "a7335249-6be5-4081-bcee-98ce30f2d201"),
            new ConversationSummary("102", "Returns by category"));
  }

  public List<ConversationSummary> list() {
    var conversation = samples.get(user.key());
    return conversation == null ? List.of() : List.of(conversation);
  }

  public ConversationSummary read(String id) {
    var conversation = samples.get(user.key());
    if (conversation == null || !conversation.id().equals(id)) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
    return conversation;
  }
}
