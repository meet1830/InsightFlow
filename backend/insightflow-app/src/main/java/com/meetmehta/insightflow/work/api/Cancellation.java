package com.meetmehta.insightflow.work.api;

import java.util.concurrent.CancellationException;

// A worker runs one blocking operation at a time. Never cancel a shared client or pool.
public final class Cancellation {
  private static final ScopedValue<Cancellation> CURRENT = ScopedValue.newInstance();
  private volatile boolean stopped;
  private Runnable abort;

  public void run(Runnable work) {
    ScopedValue.where(CURRENT, this).run(work);
  }

  public boolean stopped() {
    return stopped;
  }

  public synchronized void cancel() {
    stopped = true;
    if (abort != null) abort.run();
  }

  public interface Registration extends AutoCloseable {
    @Override
    void close();
  }

  public static Registration track(java.sql.Statement statement) {
    return onCancel(
        () -> {
          try {
            statement.cancel();
          } catch (java.sql.SQLException ignored) {
            // A concurrent close can win. The database statement timeout remains in force.
          }
        });
  }

  public static Registration onCancel(Runnable action) {
    if (!CURRENT.isBound()) return () -> {};
    var token = CURRENT.get();
    synchronized (token) {
      if (token.stopped) throw new CancellationException();
      token.abort = action;
    }
    return () -> {
      synchronized (token) {
        if (token.abort == action) token.abort = null;
      }
    };
  }
}
