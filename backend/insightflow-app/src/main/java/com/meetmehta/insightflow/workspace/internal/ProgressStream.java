package com.meetmehta.insightflow.workspace.internal;

import io.micrometer.core.instrument.MeterRegistry;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.security.concurrent.DelegatingSecurityContextRunnable;
import org.springframework.session.SessionRepository;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Service
class ProgressStream {
  private final Investigations runs;
  private final SessionRepository<?> sessions;

  private final AtomicInteger active;

  ProgressStream(Investigations runs, SessionRepository<?> sessions, MeterRegistry metrics) {
    active = metrics.gauge("insightflow.sse.connections.active", new AtomicInteger());
    this.runs = runs;
    this.sessions = sessions;
  }

  SseEmitter open(Investigations.Key key, String sessionId) throws IOException {
    var initial = runs.progress(key);
    var emitter = new SseEmitter(120000L);
    // Queue the first write before MVC initializes the emitter. A virtual thread flushing
    // the first response can otherwise race the request thread saving the Redis session.
    emitter.send(SseEmitter.event().id(Long.toString(initial.revision())).data(initial));
    if (!initial.active()) {
      emitter.complete();
      return emitter;
    }
    var closed = new AtomicBoolean();
    emitter.onCompletion(() -> closed.set(true));
    emitter.onTimeout(() -> closed.set(true));
    emitter.onError(error -> closed.set(true));
    Thread.startVirtualThread(
        new DelegatingSecurityContextRunnable(
            () -> {
              try {
                active.incrementAndGet();
                long sent = initial.revision();
                int idle = 0;
                while (!closed.get()) {
                  Thread.sleep(500);
                  if (closed.get() || sessions.findById(sessionId) == null) break;
                  var current = runs.progress(key);
                  if (current.revision() > sent) {
                    emitter.send(
                        SseEmitter.event().id(Long.toString(current.revision())).data(current));
                    sent = current.revision();
                    idle = 0;
                  } else if (++idle == 10) {
                    emitter.send(SseEmitter.event().comment("keepalive"));
                    idle = 0;
                  }
                  if (!current.active()) break;
                }
              } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
              } catch (IOException | RuntimeException disconnected) {
                // The browser rechecks the protected detail resource before reconnecting.
              } finally {
                active.decrementAndGet();
                emitter.complete();
              }
            }));
    return emitter;
  }
}
