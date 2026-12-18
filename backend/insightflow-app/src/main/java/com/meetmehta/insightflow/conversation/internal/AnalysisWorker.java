package com.meetmehta.insightflow.conversation.internal;

import static com.meetmehta.insightflow.conversation.internal.Analysis.*;
import static com.meetmehta.insightflow.conversation.internal.Analysis.Stage.*;

import com.meetmehta.insightflow.analysis.api.QueryPlanner;
import com.meetmehta.insightflow.analytics.api.QueryExecutor;
import jakarta.annotation.PreDestroy;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.security.concurrent.DelegatingSecurityContextRunnable;
import org.springframework.stereotype.Component;

@Component
class AnalysisWorker {
  private final QueryPlanner planner;
  private final QueryExecutor executor;
  private final AnalysisStore store;
  private final AnalysisEvents events;
  private final ThreadPoolExecutor workers =
      new ThreadPoolExecutor(
          3,
          3,
          0,
          TimeUnit.SECONDS,
          new ArrayBlockingQueue<>(24),
          Thread.ofPlatform().name("analysis-", 0).factory());
  private final ConcurrentMap<Long, Job> running = new ConcurrentHashMap<>();

  AnalysisWorker(
      QueryPlanner planner, QueryExecutor executor, AnalysisStore store, AnalysisEvents events) {
    this.planner = planner;
    this.executor = executor;
    this.store = store;
    this.events = events;
  }

  @PreDestroy
  void stop() {
    workers.shutdownNow();
  }

  void submit(long id, String question) {
    var job = new Job(id);
    running.put(id, job);
    try {
      workers.execute(
          new DelegatingSecurityContextRunnable(
              () -> {
                try {
                  job.run(question);
                } catch (RuntimeException failure) {
                  change(id, FAILED, Details.message("Analysis failed."));
                } finally {
                  running.remove(id);
                }
              }));
    } catch (RejectedExecutionException busy) {
      running.remove(id);
      change(id, FAILED, Details.message("All workers are busy. Please try again."));
    }
  }

  Snapshot cancel(long id) {
    var snapshot = change(id, CANCELLED, Details.message("Analysis cancelled."));
    var job = running.get(id);
    if (snapshot.stage() == CANCELLED && job != null) job.cancel();
    return snapshot;
  }

  private Snapshot change(long id, Stage stage, Details details) {
    var snapshot = store.advance(id, stage, details, List.of());
    events.publish(snapshot);
    return snapshot;
  }

  private final class Job implements QueryExecutor.Sink {
    final long id;
    final AtomicReference<Runnable> signal = new AtomicReference<>();
    volatile boolean cancelled;

    Job(long id) {
      this.id = id;
    }

    void cancel() {
      cancelled = true;
      var action = signal.getAndSet(null);
      if (action != null) action.run();
    }

    @Override
    public void onReady(Runnable action) {
      signal.set(action);
      if (cancelled || !change(id, EXECUTING, Details.message("Executing query")).active())
        cancel();
    }

    @Override
    public void onBatch(List<QueryExecutor.Row> rows) {
      var snapshot = store.advance(id, EXECUTING, null, rows);
      events.publish(snapshot);
      if (!snapshot.active()) cancel();
    }

    void run(String question) {
      if (!change(id, PLANNING, Details.message("Retrieving definitions and planning analysis"))
          .active()) return;
      switch (planner.plan(question)) {
        case QueryPlanner.Definition d ->
            change(id, DEFINITION, new Details(null, List.of(), null, null, null, d.citation()));
        case QueryPlanner.Clarification c ->
            change(
                id, CLARIFICATION, new Details(c.reason().message, c.applied(), null, null, null));
        case QueryPlanner.Stopped s ->
            change(
                id,
                switch (s) {
                  case DENIED -> DENIED;
                  case UNSUPPORTED -> UNSUPPORTED;
                  case TIMEOUT -> TIMEOUT;
                  default -> FAILED;
                },
                Details.message(s.message));
        case QueryPlanner.Candidate candidate -> {
          if (!change(id, VALIDATING, Details.message("Validating plan")).active()) return;
          switch (executor.execute(candidate.plan(), this)) {
            case QueryExecutor.Answer a ->
                change(
                    id,
                    a.empty() ? EMPTY : COMPLETED,
                    new Details(null, candidate.applied(), candidate.chart(), a, null));
            case QueryExecutor.Failure f ->
                change(
                    id,
                    switch (f) {
                      case DENIED -> DENIED;
                      case CANCELLED -> CANCELLED;
                      case TIMEOUT -> TIMEOUT;
                      default -> FAILED;
                    },
                    Details.message(
                        switch (f) {
                          case TIMEOUT -> "Query timed out.";
                          case DENIED -> "This request is not permitted.";
                          case STALE_SCHEMA, SCHEMA_UNAVAILABLE ->
                              "Analytics metadata unavailable. Try again.";
                          case CANCELLED -> "Analysis cancelled.";
                          default -> "Unable to complete this query.";
                        }));
          }
        }
      }
    }
  }
}
