package com.meetmehta.insightflow.analysis.internal;

import static java.nio.charset.StandardCharsets.UTF_8;

import com.google.genai.Client;
import com.google.genai.errors.ApiException;
import java.io.InterruptedIOException;
import java.net.http.HttpTimeoutException;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.spi.LoggingEventBuilder;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.cfg.CoercionAction;
import tools.jackson.databind.cfg.CoercionInputShape;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.type.LogicalType;

final class SpringAiModelGateway implements ModelGateway {
  private static final Logger log = LoggerFactory.getLogger(SpringAiModelGateway.class);
  private static final JsonMapper json =
      JsonMapper.builder()
          .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
          .enable(tools.jackson.databind.cfg.EnumFeature.FAIL_ON_NUMBERS_FOR_ENUMS)
          .withCoercionConfig(
              LogicalType.Enum,
              config -> config.setCoercion(CoercionInputShape.Integer, CoercionAction.Fail))
          .withCoercionConfig(
              LogicalType.Textual,
              config ->
                  config
                      .setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
                      .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
                      .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail))
          .enable(
              DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES,
              DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES,
              DeserializationFeature.FAIL_ON_NULL_CREATOR_PROPERTIES,
              DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
          .build();
  private final ChatClient chat;
  private final String model;

  SpringAiModelGateway(Client client, String model) {
    this.model = model;
    chat = client == null ? null : GeminiConfiguration.chatClient(client, model);
  }

  @Override
  public <T> T generate(Prompt<T> prompt, String input) {
    long start = System.nanoTime();
    String outcome = "SUCCESS";
    var event =
        log.atInfo().addKeyValue("promptVersion", prompt.version()).addKeyValue("model", model);
    Usage usage = null;
    try {
      if (chat == null) throw new ModelException(Failure.DISABLED);
      var instructions =
          new ClassPathResource("prompts/" + prompt.version() + ".txt").getContentAsString(UTF_8);
      var schema = new BeanOutputConverter<>(prompt.responseType()).getJsonSchema();
      var options =
          GoogleGenAiChatOptions.builder()
              .model(model)
              .responseMimeType("application/json")
              .responseSchema(schema);
      var response =
          chat.prompt()
              .messages(new SystemMessage(instructions), new UserMessage(input))
              .options(options)
              .call()
              .chatResponse();
      if (response == null) throw new ModelException(Failure.INVALID_RESPONSE);
      usage = response.getMetadata().getUsage();
      var result = response.getResult();
      if (result == null || !"STOP".equals(result.getMetadata().getFinishReason()))
        throw new ModelException(Failure.REFUSED);
      return decode(prompt.responseType(), result.getOutput().getText());
    } catch (Exception ex) {
      var failure = classify(ex, event);
      outcome = failure.name();
      // Provider exceptions may contain request or response bodies.
      throw new ModelException(failure);
    } finally {
      event
          .addKeyValue("durationMs", (System.nanoTime() - start) / 1_000_000)
          .addKeyValue("outcome", outcome);
      if (usage != null && usage.getTotalTokens() != null && usage.getTotalTokens() > 0) {
        event
            .addKeyValue("inputTokens", usage.getPromptTokens())
            .addKeyValue("outputTokens", usage.getCompletionTokens())
            .addKeyValue("totalTokens", usage.getTotalTokens());
      }
      event.log("Model call");
    }
  }

  private static <T> T decode(Class<T> type, String text) {
    try {
      // Only an otherwise valid draft wrapped in one Markdown fence qualifies.
      var body = text.strip();
      if (body.startsWith("```json\n") && body.endsWith("\n```") && body.length() > 12) {
        var draft = json.readValue(body.substring(8, body.length() - 4), type);
        if (draft instanceof Correctable eligible && eligible.canCorrectFormat())
          throw new ModelException(Failure.JSON_FENCE);
        throw new ModelException(Failure.INVALID_RESPONSE);
      }
      var value = json.readValue(text, type);
      if (value != null) return value;
    } catch (ModelException failure) {
      throw failure;
    } catch (RuntimeException ignored) {
      // Never forward parsing diagnostics containing model output.
    }
    throw new ModelException(Failure.INVALID_RESPONSE);
  }

  private static Failure classify(Exception ex, LoggingEventBuilder event) {
    for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
      if (cause instanceof ModelException error) return error.failure();
      if (cause instanceof InterruptedIOException
          || cause instanceof HttpTimeoutException
          || cause instanceof TimeoutException) return Failure.TIMEOUT;
      if (cause instanceof ApiException api) {
        event.addKeyValue("providerStatus", api.code());
        return switch (api.code()) {
          case 401, 403 -> Failure.AUTHENTICATION;
          case 404 -> Failure.MODEL_UNAVAILABLE;
          case 429 -> Failure.RATE_LIMIT;
          case 408, 504 -> Failure.TIMEOUT;
          default -> Failure.PROVIDER;
        };
      }
    }
    return Failure.PROVIDER;
  }
}
