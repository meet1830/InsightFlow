package com.meetmehta.insightflow.knowledge.internal;

import com.google.genai.Client;
import org.springframework.ai.google.genai.embedding.GoogleGenAiEmbeddingConnectionDetails;
import org.springframework.ai.google.genai.text.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.retry.*;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "ai.enabled", havingValue = "true")
class GeminiEmbeddings {
  static final String MODEL = "gemini-embedding-001";
  static final int DIMENSIONS = 768;
  // Spring AI 2.1.0 sends dimensions but omits taskType on the Gemini HTTP request.
  // Use the same provider defaults for both sides of the cosine comparison.
  private final GoogleGenAiTextEmbeddingModel model;

  GeminiEmbeddings(Client client) {
    var connection = GoogleGenAiEmbeddingConnectionDetails.builder().genAiClient(client).build();
    var options =
        GoogleGenAiTextEmbeddingOptions.builder().model(MODEL).dimensions(DIMENSIONS).build();

    model =
        new GoogleGenAiTextEmbeddingModel(
            connection, options, new RetryTemplate(RetryPolicy.withMaxRetries(0)));
  }

  float[] document(String text) {
    return model.embed(text);
  }

  float[] question(String text) {
    return model.embed(text);
  }
}
