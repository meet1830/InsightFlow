package com.meetmehta.insightflow.model.internal;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("model")
record ModelSettings(boolean enabled, String text, String embedding, Duration timeout) {
  ModelSettings {
    if (timeout.toMillis() < 1 || timeout.toMillis() > Integer.MAX_VALUE) {
      throw new IllegalArgumentException("Model timeout must fit a positive millisecond count");
    }
  }
}
