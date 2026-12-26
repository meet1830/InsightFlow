package com.meetmehta.insightflow.workspace.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.*;

import com.meetmehta.insightflow.DatabaseTest;
import com.meetmehta.insightflow.identity.api.Access;
import com.meetmehta.insightflow.work.api.Cancellation;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class InvestigationsTest extends DatabaseTest {
  private final SimpleMeterRegistry metrics = new SimpleMeterRegistry();
  @Autowired JdbcTemplate db;
  private final UUID owner = UUID.randomUUID();
  private final Access access = mock(Access.class);
  private Investigations runs;

  @BeforeEach
  void prepare() {
    when(access.requireAnalyst()).thenReturn(owner);
    db.update(
        "INSERT INTO membership(id,email,analyst) VALUES(?,?,true)",
        owner,
        owner + "@example.test");
  }

  private Investigations.Key version(String state) {
    var id = UUID.randomUUID();
    db.update("INSERT INTO conversation(id,owner_id,latest_version) VALUES(?,?,1)", id, owner);
    db.update(
        """
       INSERT INTO answer_history(owner_id,answer_id,conversation_id,version,question,answer_type,run_state)
       VALUES(?,?,?,1,'Latest orders','UNCONFIRMED',?)
       """,
        owner,
        id,
        id,
        state);
    return new Investigations.Key(id, 1);
  }

  @AfterEach
  void clean() {
    if (runs != null) runs.close();
    db.update("DELETE FROM answer_history WHERE owner_id=?", owner);
    db.update("DELETE FROM conversation WHERE owner_id=?", owner);
    db.update("DELETE FROM membership WHERE id=?", owner);
  }

  @Test
  void startupInterruptsOnlyActiveRowsWithoutReplayingThem() {
    var queued = version("QUEUED");
    var running = version("RUNNING");
    var cancelling = version("CANCELLING");
    version(null);
    runs = new Investigations(db, access, 1, 1, Duration.ofSeconds(5), metrics);
    runs.recover();
    for (var key : java.util.List.of(queued, running, cancelling)) {
      assertThat(runs.progress(key)).isEqualTo(new Investigations.Progress("INTERRUPTED", null, 1));
    }
    assertThat(
            db.queryForObject(
                "SELECT count(*) FROM answer_history WHERE owner_id=? AND run_state IS NULL AND answer_type='UNCONFIRMED'",
                Integer.class,
                owner))
        .isOne();
  }

  @Test
  void deadlineAbortsRunningWorkAndExpiresWaitingWorkBeforeItCanStart() throws Exception {
    runs = new Investigations(db, access, 1, 1, Duration.ofMillis(1000), metrics);
    var first = version("QUEUED");
    var second = version("QUEUED");
    var started = new CountDownLatch(1);
    var aborted = new CountDownLatch(1);
    var release = new CountDownLatch(1);
    var secondStarted = new AtomicBoolean();
    runs.submit(
        owner,
        first,
        System.nanoTime(),
        job -> {
          job.stage("GENERATING");
          try (var registration = Cancellation.onCancel(aborted::countDown)) {
            started.countDown();
            release.await(5, TimeUnit.SECONDS);
          } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
          }
          job.stage("VALIDATING");
        });
    try {
      assertThat(started.await(2, TimeUnit.SECONDS)).isTrue();
      runs.submit(
          owner,
          second,
          System.nanoTime(),
          job -> {
            job.stage("GENERATING");
            secondStarted.set(true);
          });
      assertThat(aborted.await(3, TimeUnit.SECONDS)).isTrue();
      await()
          .atMost(Duration.ofSeconds(2))
          .until(() -> runs.progress(second).state().equals("TIMED_OUT"));
      assertThat(secondStarted).isFalse();
      assertThat(metrics.get("insightflow.investigation.queue.wait").timer().count()).isOne();
      assertThat(
              metrics
                  .get("insightflow.investigation.stage.duration")
                  .tag("stage", "QUEUED")
                  .timer()
                  .count())
          .isGreaterThanOrEqualTo(1L);
      assertThat(metrics.get("insightflow.investigation.workers.active").gauge().value())
          .isEqualTo(1.0);
      assertThat(runs.progress(first).state()).isEqualTo("CANCELLING");
    } finally {
      release.countDown();
    }
    await()
        .atMost(Duration.ofSeconds(2))
        .until(() -> runs.progress(first).state().equals("TIMED_OUT"));
  }
}
