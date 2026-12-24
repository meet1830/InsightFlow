package com.meetmehta.insightflow.workspace.internal;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.security.concurrent.DelegatingSecurityContextRunnable;
import org.springframework.session.SessionRepository;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Service
class ProgressStream {
  private final Investigations runs;
  private final SessionRepository<?> sessions;

  ProgressStream(Investigations runs, SessionRepository<?> sessions) {
    this.runs = runs;
    this.sessions = sessions;
  }

  SseEmitter open(Investigations.Key key, String sessionId) {
    var initial = runs.progress(key);
    var emitter = new SseEmitter(120000L);
    var closed = new AtomicBoolean();
    emitter.onCompletion(() -> closed.set(true));
    emitter.onTimeout(() -> closed.set(true));
    emitter.onError(error -> closed.set(true));
    Thread.startVirtualThread(
        new DelegatingSecurityContextRunnable(
            () -> {
              try {
                var current = initial;
                long sent = -1;
                int idle = 0;
                while (!closed.get()) {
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
                  Thread.sleep(500);
                  if (sessions.findById(sessionId) == null) break;
                  current = runs.progress(key);
                }
              } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
              } catch (IOException | RuntimeException disconnected) {
                // The browser rechecks the protected detail resource before reconnecting.
              } finally {
                emitter.complete();
              }
            }));
    return emitter;
  }
}
