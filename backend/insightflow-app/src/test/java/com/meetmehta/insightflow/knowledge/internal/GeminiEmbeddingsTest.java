package com.meetmehta.insightflow.knowledge.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.genai.Client;
import com.google.genai.types.HttpOptions;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;

class GeminiEmbeddingsTest {
  @Test
  void embedsDocumentsAndQuestionsWithTheSameModelAndDimensions() throws Exception {
    var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    var requests = new CopyOnWriteArrayList<String>();
    server.createContext(
        "/",
        exchange -> {
          try (exchange) {
            requests.add(
                exchange.getRequestURI().getPath()
                    + new String(exchange.getRequestBody().readAllBytes()));
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, 0);
            exchange
                .getResponseBody()
                .write(
                    "{\"embeddings\":[{\"values\":[1,0]}],\"embedding\":{\"values\":[1,0]}}"
                        .getBytes());
          }
        });
    server.start();
    try (var client =
        Client.builder()
            .apiKey("fixture")
            .httpOptions(
                HttpOptions.builder()
                    .baseUrl("http://127.0.0.1:" + server.getAddress().getPort())
                    .build())
            .build()) {
      var adapter = new GeminiEmbeddings(client);
      assertThat(adapter.document("net sales")).containsExactly(1f, 0f);
      assertThat(adapter.question("returns")).containsExactly(1f, 0f);
      assertThat(requests.get(0)).contains("net sales", "768", "gemini-embedding-001");
      assertThat(requests.get(1)).contains("returns", "768", "gemini-embedding-001");
    } finally {
      server.stop(0);
    }
  }
}
