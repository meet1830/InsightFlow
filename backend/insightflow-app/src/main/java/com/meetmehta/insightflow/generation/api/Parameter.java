package com.meetmehta.insightflow.generation.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;

/** Normalize the wire value once. SQL placeholder compatibility belongs to validation. */
public record Parameter(Type type, Object value) {
  public enum Type {
    INTEGER,
    BOOLEAN,
    TEXT,
    DECIMAL,
    DATE,
    TIMESTAMP
  }

  public Parameter {
    if (value == null) throw new IllegalArgumentException("Missing parameter");
    value =
        switch (type) {
          case INTEGER -> {
            if (!(value instanceof Integer || value instanceof Long))
              throw new IllegalArgumentException("Expected integer");
            yield ((Number) value).longValue();
          }
          case BOOLEAN -> (Boolean) value;
          case TEXT -> (String) value;
          case DECIMAL -> new BigDecimal((String) value);
          case DATE -> LocalDate.parse((String) value);
          case TIMESTAMP -> OffsetDateTime.parse((String) value);
        };
  }
}
