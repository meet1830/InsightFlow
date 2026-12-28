package com.meetmehta.insightflow.model.internal;

import com.google.genai.types.HttpOptions;
import com.meetmehta.insightflow.model.api.ModelGateway.*;
import com.sun.net.httpserver.HttpServer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.validation.Validation;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.*;
import tools.jackson.databind.json.JsonMapper;

public abstract class GeminiFixture {
  protected final AtomicInteger calls = new AtomicInteger();
  private HttpServer server;
  protected GeminiGateway gateway;
  protected int transientFailures;
  protected java.util.function.BooleanSupplier permit = () -> true;
  protected volatile int status = 200;
  protected volatile boolean delayed;
  protected volatile boolean streamWhitespace;
  protected final java.util.concurrent.CountDownLatch disconnected =
      new java.util.concurrent.CountDownLatch(1);
  protected volatile String body;
  protected volatile String request;
  private final java.util.concurrent.ExecutorService workers =
      Executors.newVirtualThreadPerTaskExecutor();
  private final jakarta.validation.ValidatorFactory factory =
      Validation.buildDefaultValidatorFactory();

  protected final SimpleMeterRegistry metrics = new SimpleMeterRegistry();

  @BeforeEach
  protected void start() throws Exception {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.setExecutor(workers);
    server.createContext(
        "/",
        exchange -> {
          try (exchange) {
            int attempt = calls.incrementAndGet();
            request =
                exchange.getRequestURI().getPath()
                    + new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            if (streamWhitespace) {
              exchange.sendResponseHeaders(200, 0);
              try {
                while (streamWhitespace) {
                  exchange.getResponseBody().write(' ');
                  exchange.getResponseBody().flush();
                  Thread.sleep(20);
                }
              } catch (java.io.IOException closed) {
                disconnected.countDown();
              } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
              }
              return;
            }
            if (delayed) {
              try {
                Thread.sleep(5000);
              } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
              }
            }
            boolean unavailable = attempt <= transientFailures;
            if (unavailable) exchange.getResponseHeaders().set("Retry-After", "0");
            byte[] bytes = (unavailable ? "busy" : body).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(unavailable ? 503 : status, bytes.length);
            exchange.getResponseBody().write(bytes);
          }
        });
    server.start();
    gateway = create(true, "sentinel-key");
    reply("{\"label\":\"books\"}", true);
  }

  protected GeminiGateway create(boolean enabled, String key) {
    return create(enabled, key, 3);
  }

  protected GeminiGateway create(boolean enabled, String key, int seconds) {
    return new GeminiGateway(
        new ModelSettings(
            enabled, "gemini-3.5-flash-lite", "gemini-embedding-2", Duration.ofSeconds(seconds)),
        factory.getValidator(),
        key,
        HttpOptions.builder().baseUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/"),
        metrics,
        () -> permit.getAsBoolean());
  }

  @AfterEach
  protected void stop() {
    gateway.close();
    server.stop(0);
    workers.shutdownNow();
    factory.close();
  }

  protected void reply(String content, boolean usage) {
    body =
        """
    {"candidates":[{"content":{"role":"model","parts":[{"text":%s}]},"finishReason":"STOP","index":0}]%s}
    """
            .formatted(
                new JsonMapper().writeValueAsString(content),
                usage
                    ? ",\"usageMetadata\":{\"promptTokenCount\":12,\"candidatesTokenCount\":0,\"totalTokenCount\":12}"
                    : "");
  }
}
