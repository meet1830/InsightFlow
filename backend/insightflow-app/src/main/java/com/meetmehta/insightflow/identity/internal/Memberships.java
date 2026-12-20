package com.meetmehta.insightflow.identity.internal;

import jakarta.persistence.LockModeType;
import java.util.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.Repository;
import org.springframework.transaction.annotation.Transactional;

interface Memberships extends Repository<Membership, UUID> {
  Optional<Membership> findByIssuerAndSubjectAndActiveTrue(String issuer, String subject);

  Optional<Membership> findByIdAndActiveTrue(UUID id);

  List<Membership> findByActiveTrueAndBootstrapIsNullOrderByEmail();

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select m from Membership m where m.id = :id and m.active = true and m.bootstrap is null")
  Optional<Membership> lockVisible(UUID id);

  // A removed identity must never enroll again. The active indexes arbitrate racing logins.
  @Modifying
  @Query(
      value =
          """
      INSERT INTO membership (email, issuer, subject, analyst)
      SELECT :email, :issuer, :subject, true
      WHERE NOT EXISTS (
          SELECT 1 FROM membership WHERE issuer = :issuer AND subject = :subject
      )
      ON CONFLICT DO NOTHING
      """,
      nativeQuery = true)
  void enroll(String email, String issuer, String subject);

  // Bind an existing F003 bootstrap row only to the explicitly configured identity.
  @Transactional
  @Modifying
  @Query(
      value =
          """
      INSERT INTO membership (email, issuer, subject, administrator, bootstrap)
      VALUES (:email, :issuer, :subject, true, true)
      ON CONFLICT (bootstrap) DO UPDATE SET issuer = :issuer, subject = :subject
      WHERE membership.active AND membership.administrator AND membership.email = :email
        AND (membership.subject IS NULL OR
             (membership.issuer = :issuer AND membership.subject = :subject))
      """,
      nativeQuery = true)
  int bootstrap(String email, String issuer, String subject);
}
