package com.meetmehta.insightflow.analysis.internal;

import com.google.genai.Client;
import com.google.genai.types.HttpOptions;
import com.google.genai.types.HttpRetryOptions;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.google.genai.GoogleGenAiChatModel;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;

@Configuration(proxyBeanMethods = false)
class GeminiConfiguration {
  @Bean
  @ConditionalOnProperty(name = "ai.enabled", havingValue = "true")
  Client geminiClient(@Value("${GEMINI_API_KEY:}") String key) {
    return client(key, HttpOptions.builder().timeout(30_000));
  }

  static Client client(String key, HttpOptions.Builder http) {
    if (key.isBlank())
      throw new IllegalStateException("GEMINI_API_KEY is required when AI is enabled");
    // Both the Google SDK and Spring AI have independent retry policies.
    return Client.builder()
        .apiKey(key)
        .httpOptions(http.retryOptions(HttpRetryOptions.builder().attempts(1)).build())
        .build();
  }

  @Bean
  ModelGateway modelGateway(
      ObjectProvider<Client> clients, @Value("${ai.model:gemini-3.5-flash-lite}") String model) {
    return new SpringAiModelGateway(clients.getIfAvailable(), model);
  }

  static ChatClient chatClient(Client client, String model) {
    var options =
        GoogleGenAiChatOptions.builder().model(model).responseMimeType("application/json").build();
    return ChatClient.create(
        GoogleGenAiChatModel.builder()
            .genAiClient(client)
            .options(options)
            .retryTemplate(new RetryTemplate(RetryPolicy.withMaxRetries(0)))
            .build());
  }
}
