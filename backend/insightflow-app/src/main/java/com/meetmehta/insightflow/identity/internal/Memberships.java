package com.meetmehta.insightflow.identity.internal;

import jakarta.persistence.LockModeType;
import java.util.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.Repository;

interface Memberships extends Repository<Membership, UUID> {
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  Optional<Membership> findByEmailAndActiveTrue(String email);

  Optional<Membership> findByIdAndActiveTrue(UUID id);

  List<Membership> findByActiveTrueOrderByEmail();

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select m from Membership m where m.id = :id and m.active = true")
  Optional<Membership> lockActive(UUID id);

  // Let the partial unique index arbitrate simultaneous admissions.
  @Modifying
  @Query(
      value =
          "INSERT INTO membership (email, analyst) VALUES (:email, true) ON CONFLICT DO NOTHING",
      nativeQuery = true)
  int addAnalyst(String email);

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
