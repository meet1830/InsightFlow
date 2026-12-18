package com.meetmehta.insightflow.analytics.internal;

import static java.security.MessageDigest.getInstance;

import com.meetmehta.insightflow.analytics.api.SchemaCatalog;
import java.time.Instant;
import java.util.HexFormat;
import java.util.concurrent.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

@Service
class SchemaService implements SchemaCatalog {
  private final PostgresDiscovery discovery;
  private final JsonMapper mapper;
  private static final Logger log = LoggerFactory.getLogger(SchemaService.class);
  private FutureTask<Snapshot> current;

  SchemaService(PostgresDiscovery discovery, JsonMapper mapper) {
    this.discovery = discovery;
    this.mapper = mapper;
  }

  @Override
  @PreAuthorize("hasRole('ANALYST')")
  public Snapshot forPlanning() {
    return load(false);
  }

  @PreAuthorize("hasRole('ADMIN')")
  public Snapshot inspect() {
    return load(false);
  }

  @PreAuthorize("hasRole('ADMIN')")
  public Snapshot refresh() {
    return load(true);
  }

  // Select under the lock, then run outside it. FutureTask runs once even if several callers join.
  private synchronized FutureTask<Snapshot> selectAttempt(boolean refresh) {
    if (current == null
        || current.state() == Future.State.FAILED
        || (refresh && current.isDone())) {
      current = new FutureTask<>(this::discover);
    }
    return current;
  }

  // Execution must never trigger discovery or wait on an in-flight refresh.
  synchronized Snapshot published() {
    return current != null && current.state() == Future.State.SUCCESS ? current.resultNow() : null;
  }

  private Snapshot load(boolean refresh) {
    var attempt = selectAttempt(refresh);
    attempt.run();
    try {
      return attempt.get();
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      throw new Unavailable();
    } catch (ExecutionException failure) {
      if (failure.getCause() instanceof RuntimeException cause) throw cause;
      if (failure.getCause() instanceof Error error) throw error;
      throw new IllegalStateException(failure.getCause());
    }
  }

  private Snapshot discover() throws java.security.NoSuchAlgorithmException {
    try {
      var tables = discovery.read();
      var hash = getInstance("SHA-256").digest(mapper.writeValueAsBytes(tables));
      log.info("Schema discovery completed tables={}", tables.size());
      return new Snapshot(HexFormat.of().formatHex(hash), Instant.now(), tables);
    } catch (DataAccessException failure) {
      log.warn("Schema discovery failed category=DATABASE_ACCESS");
      throw new Unavailable();
    }
  }
}
