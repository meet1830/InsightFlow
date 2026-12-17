package com.meetmehta.insightflow.analytics.internal;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.meetmehta.insightflow.analytics.api.SchemaCatalog.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.locks.LockSupport;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import tools.jackson.databind.json.JsonMapper;

class SchemaServiceTest {
  private final PostgresDiscovery discovery = mock(PostgresDiscovery.class);
  private final SchemaService service = new SchemaService(discovery, JsonMapper.builder().build());

  @Test
  void snapshotProtectsBothLevelsFromChanges() {
    var columns =
        new ArrayList<>(
            List.of(new Column("id", "integer", "Identifier", false, true, true, null)));
    var tables = new ArrayList<>(List.of(new Table("orders", "Orders", columns)));
    when(discovery.read()).thenReturn(tables);
    var snapshot = service.inspect();
    tables.clear();
    columns.clear();
    assertThat(snapshot.tables().getFirst().columns()).hasSize(1);
    assertThatThrownBy(snapshot.tables()::clear).isInstanceOf(UnsupportedOperationException.class);
    assertThatThrownBy(snapshot.tables().getFirst().columns()::clear)
        .isInstanceOf(UnsupportedOperationException.class);
  }

  @Test
  void concurrentFirstReadsShareOneSnapshot() throws Exception {
    var calls = overlappingCalls(false);
    var snapshot = calls.getFirst().get();
    assertThat(calls.getLast().get()).isSameAs(snapshot);
    assertThat(service.inspect()).isSameAs(snapshot);
    verify(discovery).read();
  }

  @Test
  void concurrentReadersShareFailureAndNextRefreshRecovers() throws Exception {
    for (var call : overlappingCalls(true)) {
      assertThatThrownBy(call::get).hasCauseInstanceOf(Unavailable.class);
    }
    verify(discovery).read();
    assertThat(service.refresh()).isSameAs(service.inspect());
    verify(discovery, times(2)).read();
  }

  private List<Future<Snapshot>> overlappingCalls(boolean fail) throws Exception {
    var entered = new CountDownLatch(1);
    var release = new CountDownLatch(1);
    when(discovery.read())
        .thenAnswer(
            invocation -> {
              entered.countDown();
              if (!release.await(10, TimeUnit.SECONDS))
                throw new AssertionError("Discovery stalled");
              if (fail) throw new DataAccessResourceFailureException("test outage");
              return List.of();
            })
        .thenReturn(List.of());

    try (var executor = Executors.newFixedThreadPool(2)) {
      var first = executor.submit(service::inspect);
      try {
        assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
        var reader = new CompletableFuture<Thread>();
        var second =
            executor.submit(
                () -> {
                  reader.complete(Thread.currentThread());
                  return service.forPlanning();
                });
        // Release the first attempt only once the other caller has joined it.
        var thread = reader.get(5, TimeUnit.SECONDS);
        var deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!(LockSupport.getBlocker(thread) instanceof FutureTask<?>)
            && !second.isDone()
            && System.nanoTime() < deadline) Thread.sleep(1);
        assertThat(LockSupport.getBlocker(thread)).isInstanceOf(FutureTask.class);
        return List.of(first, second);
      } finally {
        release.countDown();
      }
    }
  }
}
