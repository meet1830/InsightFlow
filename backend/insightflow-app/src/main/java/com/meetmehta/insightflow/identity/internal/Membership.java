package com.meetmehta.insightflow.identity.internal;

import jakarta.persistence.*;
import java.util.UUID;

@Entity
class Membership {
  @Id UUID id;
  String email;
  String issuer;
  String subject;
  boolean active;
  boolean administrator;
  boolean analyst;
}
