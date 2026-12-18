package com.meetmehta.insightflow.conversation.internal;

import java.util.*;
import org.springframework.data.repository.Repository;

interface Conversations extends Repository<Conversation, Long> {
  Conversation save(Conversation conversation);

  Optional<Conversation> findByIdAndIssuerAndSubject(long id, String issuer, String subject);

  List<Conversation> findByIssuerAndSubjectOrderByIdDesc(String issuer, String subject);
}
