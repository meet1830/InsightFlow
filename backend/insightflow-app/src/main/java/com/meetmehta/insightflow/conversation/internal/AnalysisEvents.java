package com.meetmehta.insightflow.conversation.internal;

import com.meetmehta.insightflow.conversation.internal.Analysis.Snapshot;
import java.io.IOException;
import java.util.concurrent.*;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Component
class AnalysisEvents {
  private final ConcurrentMap<String, CopyOnWriteArraySet<Subscription>> listeners =
      new ConcurrentHashMap<>();

  SseEmitter subscribe(long id, AnalysisStore store) {
    String key = Long.toString(id);
    var sub = new Subscription();
    listeners.compute(
        key,
        (k, set) -> {
          if (set == null) set = new CopyOnWriteArraySet<>();
          set.add(sub);
          return set;
        });
    Runnable remove =
        () -> {
          sub.closed = true;
          listeners.computeIfPresent(
              key,
              (k, set) -> {
                set.remove(sub);
                return set.isEmpty() ? null : set;
              });
        };
    sub.emitter.onCompletion(remove);
    sub.emitter.onTimeout(remove);
    sub.emitter.onError(error -> remove.run());
    try {
      // Register before re-reading to close the race with the last commit.
      sub.offer(store.read(id));
      Thread.startVirtualThread(
          () -> {
            try {
              sub.send();
            } finally {
              remove.run();
            }
          });
      return sub.emitter;
    } catch (RuntimeException failure) {
      remove.run();
      throw failure;
    }
  }

  void publish(Snapshot snapshot) {
    var set = listeners.get(snapshot.analysisId());
    if (set != null) set.forEach(sub -> sub.offer(snapshot));
  }

  private static final class Subscription {
    final SseEmitter emitter = new SseEmitter(120000L);
    final BlockingQueue<Snapshot> pending = new ArrayBlockingQueue<>(16);
    volatile boolean closed;
    long latest = -1;

    synchronized void offer(Snapshot snapshot) {
      if (snapshot.sequence() <= latest) return;
      latest = snapshot.sequence();
      // A slow client can skip previews. Never block the source cursor.
      if (!pending.offer(snapshot)) {
        pending.clear();
        pending.offer(snapshot);
      }
    }

    void send() {
      try {
        while (!closed) {
          var next = pending.poll(15, TimeUnit.SECONDS);
          if (next == null) {
            emitter.send(SseEmitter.event().comment("keepalive"));
            continue;
          }
          emitter.send(SseEmitter.event().id(Long.toString(next.sequence())).data(next));
          if (!next.active()) {
            emitter.complete();
            return;
          }
        }
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        emitter.complete();
      } catch (IOException | IllegalStateException disconnected) {
        /* Servlet container completes disconnected streams. */
      }
    }
  }
}
