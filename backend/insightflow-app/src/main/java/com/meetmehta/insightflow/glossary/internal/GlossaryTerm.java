package com.meetmehta.insightflow.glossary.internal;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
class GlossaryTerm {
  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  UUID id;

  String term;
  String definition;
  String editor;
  Instant changedAt;
  @Version long version;
}
