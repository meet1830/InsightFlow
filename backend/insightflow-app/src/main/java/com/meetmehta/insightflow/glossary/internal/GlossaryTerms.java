package com.meetmehta.insightflow.glossary.internal;

import java.util.UUID;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;

interface GlossaryTerms extends JpaRepository<GlossaryTerm, UUID> {
  @Query(
      """
 select t from GlossaryTerm t
 where locate(lower(:query),lower(t.term)) > 0
 or locate(lower(:query),lower(t.definition)) > 0
 order by lower(t.term)
 """)
  Slice<GlossaryTerm> search(String query, Pageable page);
}
