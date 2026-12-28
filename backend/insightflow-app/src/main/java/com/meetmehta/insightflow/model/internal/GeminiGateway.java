package com.meetmehta.insightflow.model.internal;

import com.google.genai.Client;
import com.google.genai.errors.ApiException;
import com.google.genai.types.ClientOptions;
import com.google.genai.types.HttpOptions;
import com.google.genai.types.HttpRetryOptions;
import com.meetmehta.insightflow.model.api.ModelGateway;
import com.meetmehta.insightflow.usage.api.UsageLimits;
import com.meetmehta.insightflow.work.api.Cancellation;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.validation.Validator;
import java.io.InterruptedIOException;
import java.time.Duration;
import okhttp3.Call;
import okhttp3.EventListener;
import okhttp3.OkHttpClient;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.ai.google.genai.GoogleGenAiChatModel;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.cfg.CoercionAction;
import tools.jackson.databind.cfg.CoercionInputShape;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.type.LogicalType;

@Component
@EnableConfigurationProperties(ModelSettings.class)
final class GeminiGateway implements ModelGateway, AutoCloseable {
  private static final JsonMapper JSON =
      JsonMapper.builder()
          .enable(
              DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES,
              DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
          .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
          .withCoercionConfig(
              LogicalType.Textual,
              config ->
                  config
                      .setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
                      .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
                      .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail))
          .build();
  private final ModelSettings settings;
  private final Validator validator;
  private final Client client;
  private final GoogleGenAiChatModel model;

  private final MeterRegistry metrics;

  @Autowired
  GeminiGateway(
      ModelSettings settings,
      Validator validator,
      @Value("${GEMINI_API_KEY:}") String key,
      org.springframework.core.env.Environment env,
      UsageLimits limits,
      MeterRegistry metrics) {
    this(
        settings,
        validator,
        env.matchesProfiles("performance") ? "offline" : key,
        env.matchesProfiles("performance")
            ? HttpOptions.builder().baseUrl("http://model-stub:8000/")
            : HttpOptions.builder(),
        metrics,
        limits::modelAttempt);
  }

  GeminiGateway(
      ModelSettings settings,
      Validator validator,
      String key,
      HttpOptions.Builder http,
      MeterRegistry metrics) {
    this(settings, validator, key, http, metrics, () -> true);
  }

  private final java.util.function.BooleanSupplier permitAttempt;

  private static class LimitExceeded extends java.io.IOException {}

  GeminiGateway(
      ModelSettings settings,
      Validator validator,
      String key,
      HttpOptions.Builder http,
      MeterRegistry metrics,
      java.util.function.BooleanSupplier permitAttempt) {
    this.permitAttempt = permitAttempt;
    this.metrics = metrics;
    this.settings = settings;
    this.validator = validator;
    if (!settings.enabled() || key.isBlank()) {
      client = null;
      model = null;
      return;
    }
    // Only the HTTP interceptor retries. Keep SDK and Spring AI attempts at one.
    client =
        Client.builder()
            .apiKey(key)
            .clientOptions(
                ClientOptions.builder().customHttpClient(transport(settings.timeout())).build())
            .httpOptions(
                http.timeout(Math.toIntExact(settings.timeout().toMillis()))
                    .retryOptions(
                        HttpRetryOptions.builder()
                            .attempts(1)
                            .httpStatusCodes(java.util.List.<Integer>of()))
                    .build())
            .build();
    model =
        GoogleGenAiChatModel.builder()
            .genAiClient(client)
            .retryTemplate(new RetryTemplate(error -> false))
            .options(
                GoogleGenAiChatOptions.builder()
                    .model(settings.text())
                    .responseMimeType("application/json")
                    .build())
            .build();
  }

  // The SDK skips its HTTP timeout defaults when given a custom client.
  private OkHttpClient transport(Duration timeout) {
    return new OkHttpClient.Builder()
        .callTimeout(timeout)
        .readTimeout(timeout)
        .connectTimeout(timeout)
        .writeTimeout(timeout)
        .retryOnConnectionFailure(false)
        .addInterceptor(GeminiGateway::retryServerErrors)
        .addNetworkInterceptor(
            chain -> {
              try {
                if (!permitAttempt.getAsBoolean()) throw new LimitExceeded();
              } catch (org.springframework.dao.DataAccessException unavailable) {
                throw new java.io.IOException("Cannot check AI allowance");
              }
              metrics.counter("insightflow.model.calls").increment();
              var response = chain.proceed(chain.request());
              // OkHttp can replay a 503 with Retry-After: 0 independently of our budget.
              if (response.code() == 503 && "0".equals(response.header("Retry-After")))
                return response.newBuilder().removeHeader("Retry-After").build();
              return response;
            })
        .eventListenerFactory(
            call ->
                new EventListener() {
                  private Cancellation.Registration registration;

                  @Override
                  public void callStart(Call request) {
                    try {
                      registration = Cancellation.onCancel(request::cancel);
                    } catch (java.util.concurrent.CancellationException stopped) {
                      request.cancel();
                    }
                  }

                  @Override
                  public void callEnd(Call request) {
                    if (registration != null) registration.close();
                  }

                  @Override
                  public void callFailed(Call request, java.io.IOException failure) {
                    if (registration != null) registration.close();
                  }
                })
        .build();
  }

  // One OkHttp call deadline covers all attempts and waits.
  private static okhttp3.Response retryServerErrors(okhttp3.Interceptor.Chain chain)
      throws java.io.IOException {
    for (int retry = 0; ; retry++) {
      var response = chain.proceed(chain.request());
      if (response.code() < 500 || response.code() >= 600 || retry == 4) return response;
      response.close();
      try {
        long until = System.nanoTime() + Duration.ofMillis(500L << retry).toNanos();
        while (System.nanoTime() < until) {
          if (chain.call().isCanceled()) throw new InterruptedIOException("Request cancelled");
          Thread.sleep(25);
        }
      } catch (InterruptedException interrupted) {
        Thread.currentThread().interrupt();
        throw new InterruptedIOException("Retry interrupted");
      }
    }
  }

  @Override
  public <T extends Record> Result<T> generate(ModelGateway.Prompt<T> prompt, String input) {
    long start = System.nanoTime();
    Result<T> result = invoke(prompt, input, start);
    var data = result.metadata();
    metrics
        .timer(
            "insightflow.model.duration",
            "outcome",
            result instanceof Failure<?> f ? f.reason().name() : "SUCCESS")
        .record(data.elapsed());
    if (data.inputTokens() != null)
      metrics
          .counter("insightflow.model.tokens", "direction", "input")
          .increment(data.inputTokens());
    if (data.outputTokens() != null)
      metrics
          .counter("insightflow.model.tokens", "direction", "output")
          .increment(data.outputTokens());
    LoggerFactory.getLogger(GeminiGateway.class)
        .info(
            "model={} promptVersion={} outcome={} durationMs={} inputTokens={} outputTokens={}",
            data.model(),
            data.version(),
            result instanceof Failure<?> failure ? failure.reason() : "SUCCESS",
            data.elapsed().toMillis(),
            data.inputTokens(),
            data.outputTokens());
    return result;
  }

  private <T extends Record> Result<T> invoke(
      ModelGateway.Prompt<T> prompt, String input, long start) {
    if (model == null) return new Failure<>(Reason.UNAVAILABLE, metadata(prompt, start, null));
    String format = new BeanOutputConverter<>(prompt.type()).getFormat();
    var request =
        new org.springframework.ai.chat.prompt.Prompt(
            new SystemMessage(prompt.instructions() + "\n" + format), new UserMessage(input));
    org.springframework.ai.chat.model.ChatResponse response;
    try {
      response = model.call(request);
    } catch (RuntimeException ex) {
      return new Failure<>(classify(ex), metadata(prompt, start, null));
    }
    Usage usage = response.getMetadata().getUsage();
    try {
      String content = response.getResult().getOutput().getText();
      T value = JSON.readValue(content, prompt.type());
      if (value != null && validator.validate(value).isEmpty())
        return new Success<>(value, metadata(prompt, start, usage));
    } catch (RuntimeException invalid) {
      // Parser errors can contain private response fragments.
    }
    return new Failure<>(Reason.INVALID_OUTPUT, metadata(prompt, start, usage));
  }

  private Metadata metadata(ModelGateway.Prompt<?> prompt, long start, Usage usage) {
    // Spring AI maps missing Gemini usage to three zeros. Every request includes prompt tokens.
    boolean reported =
        usage != null && usage.getTotalTokens() != null && usage.getTotalTokens() > 0;
    return new Metadata(
        prompt.version(),
        settings.text(),
        Duration.ofNanos(System.nanoTime() - start),
        reported ? usage.getPromptTokens() : null,
        reported ? usage.getCompletionTokens() : null);
  }

  private Reason classify(Throwable error) {
    for (Throwable cause = error; cause != null; cause = cause.getCause()) {
      if (cause instanceof LimitExceeded) return Reason.RATE_LIMITED;
      if (cause instanceof ApiException api && api.code() == 429) return Reason.RATE_LIMITED;
      if (cause instanceof InterruptedIOException
          || cause instanceof java.util.concurrent.TimeoutException) return Reason.TIMEOUT;
    }
    return Reason.UNAVAILABLE;
  }

  @Override
  public void close() {
    if (client != null) client.close();
  }
}
