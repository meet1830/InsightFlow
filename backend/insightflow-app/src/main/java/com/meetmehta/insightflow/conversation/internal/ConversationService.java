package com.meetmehta.insightflow.conversation.internal;

import com.meetmehta.insightflow.identity.api.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
@PreAuthorize("hasRole('ANALYST')")
class ConversationService {
  private final CurrentUser user;
  private final Conversations conversations;

  ConversationService(CurrentUser user, Conversations conversations) {
    this.user = user;
    this.conversations = conversations;
  }

  public List<ConversationSummary> list() {
    var owner = user.key();
    return conversations
        .findByIssuerAndSubjectOrderByIdDesc(owner.issuer(), owner.subject())
        .stream()
        .map(Conversation::summary)
        .toList();
  }

  public ConversationSummary read(String id) {
    var owner = user.key();
    try {
      return conversations
          .findByIdAndIssuerAndSubject(Long.parseLong(id), owner.issuer(), owner.subject())
          .orElseThrow(ConversationService::missing)
          .summary();
    } catch (NumberFormatException e) {
      throw missing();
    }
  }

  static ResponseStatusException missing() {
    return new ResponseStatusException(HttpStatus.NOT_FOUND);
  }
}
