package com.meetmehta.insightflow.glossary.internal;

import com.meetmehta.insightflow.glossary.api.GlossaryWriter;
import com.meetmehta.insightflow.identity.api.Access;
import java.time.Instant;
import java.util.*;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
class GlossaryService implements GlossaryWriter {
  private final GlossaryTerms terms;
  private final Access access;

  GlossaryService(GlossaryTerms terms, Access access) {
    this.terms = terms;
    this.access = access;
  }

  record Entry(
      UUID id, String term, String definition, String editor, Instant changedAt, long version) {
    static Entry from(GlossaryTerm row) {
      return new Entry(row.id, row.term, row.definition, row.editor, row.changedAt, row.version);
    }
  }

  record Results(String alias, List<Entry> entries, boolean hasNext) {}

  @Transactional(readOnly = true)
  public Results search(String query, int page) {
    String alias = access.requireAnalystAlias();
    if (page < 0 || page > Integer.MAX_VALUE / 20 || query.length() > 4000 || query.indexOf(0) >= 0)
      throw Failure.invalid();
    var slice = terms.search(query.strip(), PageRequest.of(page, 20));
    return new Results(alias, slice.stream().map(Entry::from).toList(), slice.hasNext());
  }

  @Transactional(readOnly = true)
  public Entry read(UUID id) {
    access.requireAnalyst();
    return Entry.from(find(id));
  }

  public Entry create(String term, String definition) {
    String editor = access.requireAnalystAlias();
    return save(new GlossaryTerm(), term, definition, editor);
  }

  public Entry update(UUID id, long version, String term, String definition) {
    String editor = access.requireAnalystAlias();
    return save(current(id, version), term, definition, editor);
  }

  @Override
  public void confirm(Proposal proposal) {
    var previous = proposal.previous();
    try {
      if (previous == null) create(proposal.term(), proposal.definition());
      else update(previous.id(), previous.version(), previous.term(), proposal.definition());
    } catch (Failure | org.springframework.dao.OptimisticLockingFailureException changed) {
      throw new Changed();
    } catch (org.springframework.dao.DataIntegrityViolationException duplicate) {
      if (duplicate.getMostSpecificCause() instanceof java.sql.SQLException sql
          && "23505".equals(sql.getSQLState())) throw new Changed();
      throw duplicate;
    }
  }

  public void delete(UUID id, long version) {
    access.requireAnalyst();
    terms.delete(current(id, version));
    terms.flush();
  }

  private GlossaryTerm find(UUID id) {
    return terms
        .findById(id)
        .orElseThrow(
            () -> new Failure(HttpStatus.NOT_FOUND, "DELETED", "This term no longer exists."));
  }

  private GlossaryTerm current(UUID id, long version) {
    var row = find(id);
    if (row.version != version) throw Failure.stale();
    return row;
  }

  private Entry save(GlossaryTerm row, String term, String definition, String editor) {
    if (term.isBlank()
        || definition.isBlank()
        || term.strip().length() > 160
        || definition.strip().length() > 4000
        || term.indexOf(0) >= 0
        || definition.indexOf(0) >= 0) throw Failure.invalid();
    row.term = term.strip();
    row.definition = definition.strip();
    row.editor = editor;
    row.changedAt = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    return Entry.from(terms.saveAndFlush(row));
  }

  static class Failure extends RuntimeException {
    final HttpStatus status;
    final String code;

    Failure(HttpStatus status, String code, String message) {
      super(message);
      this.status = status;
      this.code = code;
    }

    static Failure invalid() {
      return new Failure(
          HttpStatus.BAD_REQUEST, "INVALID", "Check the term, definition and request parameters.");
    }

    static Failure stale() {
      return new Failure(HttpStatus.CONFLICT, "STALE", "Another analyst changed this term.");
    }
  }
}
