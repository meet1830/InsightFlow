package com.meetmehta.insightflow.conversation.internal;

import com.meetmehta.insightflow.identity.api.UserKey;
import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "conversations")
class Conversation {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  Long id;

  String issuer;
  String subject;

  @Column(columnDefinition = "text")
  String title;

  Instant createdAt;

  protected Conversation() {}

  Conversation(UserKey owner, String question) {
    issuer = owner.issuer();
    subject = owner.subject();
    title = question;
    createdAt = Instant.now();
  }

  ConversationSummary summary() {
    return new ConversationSummary(id.toString(), title);
  }
}
