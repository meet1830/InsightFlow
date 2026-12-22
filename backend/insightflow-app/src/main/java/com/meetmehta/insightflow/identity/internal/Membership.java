package com.meetmehta.insightflow.identity.internal;

import jakarta.persistence.*;
import java.util.UUID;

@Entity
class Membership {
  @Id UUID id;

  @Column(insertable = false, updatable = false)
  long aliasNumber;

  String email;
  String issuer;
  String subject;
  boolean active;
  Boolean bootstrap;
  boolean administrator;
  boolean analyst;
}
