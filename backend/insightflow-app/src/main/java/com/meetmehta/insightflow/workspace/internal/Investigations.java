package com.meetmehta.insightflow.workspace.internal;

import com.meetmehta.insightflow.identity.api.Access;
import com.meetmehta.insightflow.work.api.Cancellation;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.concurrent.DelegatingSecurityContextRunnable;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

@Service
class Investigations {
  record Key(UUID id, int version) {}

  static boolean active(String state) {
    return "QUEUED".equals(state) || "RUNNING".equals(state) || "CANCELLING".equals(state);
  }

  record Progress(String state, String stage, long revision) {
    boolean active() {
      return Investigations.active(state);
    }
  }

  private final JdbcTemplate db;
  private final Access access;
  private final ThreadPoolExecutor workers;
  private final ScheduledExecutorService monitor;
  private final Map<Key, Job> jobs = new ConcurrentHashMap<>();
  private final Duration timeout;
  private final MeterRegistry metrics;

  Investigations(
      JdbcTemplate db,
      Access access,
      @Value("${investigation.workers:2}") int count,
      @Value("${investigation.queue:4}") int capacity,
      @Value("${investigation.timeout:90s}") Duration timeout,
      MeterRegistry metrics) {
    this.metrics = metrics;
    this.db = db;
    this.access = access;
    this.timeout = timeout;
    if (timeout.isNegative() || timeout.isZero())
      throw new IllegalArgumentException("Invalid investigation timeout");
    recover();
    workers =
        new ThreadPoolExecutor(
            count,
            count,
            0,
            TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(capacity),
            Thread.ofPlatform().name("investigation-", 0).factory());
    metrics.gauge(
        "insightflow.investigation.workers.active", workers, ThreadPoolExecutor::getActiveCount);
    metrics.gauge("insightflow.investigation.queue.size", workers, w -> w.getQueue().size());
    var scheduler = new ScheduledThreadPoolExecutor(Math.max(2, count));
    scheduler.setRemoveOnCancelPolicy(true);
    monitor = scheduler;
    monitor.scheduleWithFixedDelay(this::checkMemberships, 1, 1, TimeUnit.SECONDS);
  }

  // Only one application instance owns the queue.
  void recover() {
    db.update(
        """
      UPDATE answer_history SET run_state='INTERRUPTED',stage=NULL,revision=revision+1,
      answer_type='FAILED',message='Interrupted by restart. Retry to start a new version.'
      WHERE run_state IN ('QUEUED','RUNNING','CANCELLING')
      """);
  }

  private void checkMemberships() {
    for (var job : jobs.values()) {
      try {
        if (db.queryForList(
                "SELECT id FROM membership WHERE id=? AND active AND analyst",
                UUID.class,
                job.owner)
            .isEmpty()) job.stop("CANCELLED", "Access ended.");
      } catch (RuntimeException unavailable) {
        job.token.cancel();
      }
    }
  }

  @PreDestroy
  void close() {
    monitor.shutdownNow();
    workers.shutdown();
    jobs.values()
        .forEach(
            job ->
                job.stop("INTERRUPTED", "Interrupted by restart. Retry to start a new version."));
    workers.shutdownNow();
  }

  Progress progress(Key key) {
    return db
        .query(
            """
      SELECT run_state,stage,revision FROM answer_history
      WHERE conversation_id=? AND version=? AND owner_id=? AND run_state IS NOT NULL
      """,
            (rs, n) -> new Progress(rs.getString(1), rs.getString(2), rs.getLong(3)),
            key.id,
            key.version,
            access.requireAnalyst())
        .stream()
        .findFirst()
        .orElseThrow(
            () -> new QuestionService.Failure(HttpStatus.NOT_FOUND, "Resource not found."));
  }

  void cancel(Key key) {
    if (progress(key).active()) {
      var job = jobs.get(key);
      if (job != null) job.stop("CANCELLED", "Investigation cancelled.");
      else {
        // A second tab can see committed history just before executor admission.
        int changed =
            db.update(
                """
          UPDATE answer_history SET run_state='CANCELLED',revision=revision+1,answer_type='FAILED',
          message='Investigation cancelled.' WHERE conversation_id=? AND version=? AND run_state='QUEUED'
          """,
                key.id,
                key.version);
        if (changed == 0) {
          job = jobs.get(key);
          if (job != null) job.stop("CANCELLED", "Investigation cancelled.");
        }
      }
    }
  }

  void submit(UUID owner, Key key, long start, Consumer<Job> work) {
    var job = new Job(owner, key, start, work);
    synchronized (job) {
      jobs.put(key, job);
      try {
        workers.execute(job);
        job.alarm =
            monitor.schedule(
                () -> job.stop("TIMED_OUT", "Investigation timed out. Try a narrower question."),
                timeout.toNanos() - (System.nanoTime() - start),
                TimeUnit.NANOSECONDS);
      } catch (RejectedExecutionException full) {
        jobs.remove(key, job);
        metrics.counter("insightflow.investigation.rejected").increment();
        String message = "Investigation queue is full. Retry later.";
        job.fail("FAILED", message);
        LoggerFactory.getLogger(Investigations.class).warn("Investigation queue full");
        var error = new QuestionService.Failure(HttpStatus.SERVICE_UNAVAILABLE, message);
        error.conversationId = key.id;
        error.version = key.version;
        throw error;
      }
    }
  }

  final class Job implements Runnable {
    final UUID owner;
    final Key key;
    final long start;
    final Cancellation token = new Cancellation();
    final Runnable task;
    ScheduledFuture<?> alarm;
    String outcome;
    String reason;
    boolean completed;
    String stage = "QUEUED";
    long entered;
    final long queued = System.nanoTime();

    Job(UUID owner, Key key, long start, Consumer<Job> work) {
      this.owner = owner;
      this.key = key;
      this.start = start;
      this.entered = start;
      // Capture the immutable authentication independently of logout clearing the request context.
      var context = SecurityContextHolder.createEmptyContext();
      context.setAuthentication(SecurityContextHolder.getContext().getAuthentication());
      task =
          new DelegatingSecurityContextRunnable(() -> token.run(() -> work.accept(this)), context);
    }

    synchronized void stage(String next) {
      if (token.stopped() || System.nanoTime() - start >= timeout.toNanos())
        throw new CancellationException();
      int changed =
          db.update(
              """
        UPDATE answer_history SET run_state='RUNNING',stage=?,revision=revision+1
        WHERE conversation_id=? AND version=? AND run_state IN ('QUEUED','RUNNING')
        """,
              next,
              key.id,
              key.version);
      if (changed != 1) throw new CancellationException();
      recordTime(next);
    }

    private void recordTime(String next) {
      long now = System.nanoTime();
      LoggerFactory.getLogger(Investigations.class)
          .info("stage={} durationMs={} next={}", stage, (now - entered) / 1_000_000, next);
      metrics
          .timer("insightflow.investigation.stage.duration", "stage", stage)
          .record(now - entered, TimeUnit.NANOSECONDS);
      entered = now;
      stage = next;
    }

    synchronized void stop(String state, String message) {
      if (outcome != null || jobs.get(key) != this) return;
      if (db.update(
              """
        UPDATE answer_history SET run_state='CANCELLING',stage=NULL,revision=revision+1
        WHERE conversation_id=? AND version=? AND run_state IN ('QUEUED','RUNNING')
        """,
              key.id,
              key.version)
          == 0) return;
      outcome = state;
      reason = message;
      token.cancel();
      if (workers.remove(this)) cleanup();
    }

    void fail(String state, String message) {
      db.update(
          """
        UPDATE answer_history SET run_state=?,stage=NULL,revision=revision+1,answer_type='FAILED',message=?
        WHERE conversation_id=? AND version=? AND run_state IN ('QUEUED','RUNNING','CANCELLING')
        """,
          state,
          message,
          key.id,
          key.version);
    }

    @Override
    public void run() {
      try {
        metrics
            .timer("insightflow.investigation.queue.wait")
            .record(System.nanoTime() - queued, TimeUnit.NANOSECONDS);
        task.run();
        completed = true;
      } catch (QuestionService.Failure failure) {
        synchronized (this) {
          if (outcome == null) reason = failure.getMessage();
        }
      } catch (RuntimeException failure) {
        // Driver and model exceptions may contain private input.
      } finally {
        cleanup();
      }
    }

    private synchronized void cleanup() {
      if (alarm != null) alarm.cancel(false);
      try {
        if (completed) {
          recordTime("COMPLETED");
          return;
        }
        if (outcome == null && System.nanoTime() - start >= timeout.toNanos()) {
          outcome = "TIMED_OUT";
          reason = "Investigation timed out.";
        }

        fail(
            outcome == null ? "FAILED" : outcome,
            reason == null ? "Analysis could not be completed." : reason);
        recordTime(outcome == null ? "FAILED" : outcome);
      } finally {
        metrics
            .timer(
                "insightflow.investigation.duration",
                "outcome",
                completed ? "COMPLETED" : outcome == null ? "FAILED" : outcome)
            .record(System.nanoTime() - start, TimeUnit.NANOSECONDS);
        jobs.remove(key, this);
      }
    }
  }
}
