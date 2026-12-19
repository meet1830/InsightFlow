package com.meetmehta.insightflow.identity.internal;

import jakarta.persistence.LockModeType;
import java.util.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.Repository;

interface Memberships extends Repository<Membership, UUID> {
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  Optional<Membership> findByEmailAndActiveTrue(String email);

  Optional<Membership> findByIssuerAndSubjectAndActiveTrue(String issuer, String subject);

  @Modifying
  @Query(
      value =
          """
              INSERT INTO membership (email, administrator, bootstrap)
              VALUES (:email, true, true)
              ON CONFLICT DO NOTHING
    """,
      nativeQuery = true)
  void bootstrap(String email);
}
