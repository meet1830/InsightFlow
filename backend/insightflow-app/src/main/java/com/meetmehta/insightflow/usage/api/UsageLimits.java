package com.meetmehta.insightflow.usage.api;

import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

@Component
public class UsageLimits {
  public enum Admission {
    ALLOWED,
    PERSONAL,
    SHARED,
    MODEL
  }

  // Check all ceilings before spending any. The last key is the model counter.
  private static final DefaultRedisScript<Long> DAILY =
      new DefaultRedisScript<>(
          """
      for i,key in ipairs(KEYS) do
        if tonumber(redis.call('GET',key) or '0') >= tonumber(ARGV[i]) then return i end
      end
      for i=1,tonumber(ARGV[#KEYS+1]) do
        redis.call('INCR',KEYS[i])
        redis.call('EXPIREAT',KEYS[i],ARGV[#KEYS+2])
      end
      return 0
      """,
          Long.class);

  private final StringRedisTemplate redis;
  private final int modelLimit;
  private final boolean enabled;

  public UsageLimits(
      StringRedisTemplate redis,
      @Value("${usage.enabled:false}") boolean enabled,
      @Value("${usage.model-limit:3000}") int modelLimit) {
    this.redis = redis;
    this.enabled = enabled;
    if (modelLimit < 1) throw new IllegalArgumentException("Expected positive model allowance");
    this.modelLimit = modelLimit;
  }

  // Align calendar days with Gemini, including daylight saving transitions.
  private static final ZoneId PACIFIC = ZoneId.of("America/Los_Angeles");

  private static String reset(LocalDate day) {
    return Long.toString(day.plusDays(1).atStartOfDay(PACIFIC).toEpochSecond());
  }

  public Admission question(UUID owner) {
    if (!enabled) return Admission.ALLOWED;
    var day = LocalDate.now(PACIFIC);
    String prefix = "usage:" + day + ":";
    long result =
        redis.execute(
            DAILY,
            List.of(prefix + owner, prefix + "questions", prefix + "model"),
            "50",
            "250",
            Integer.toString(modelLimit),
            "2",
            reset(day));
    return Admission.values()[Math.toIntExact(result)];
  }

  public boolean modelAttempt() {
    if (!enabled) return true;
    var day = LocalDate.now(PACIFIC);
    return redis.execute(
            DAILY,
            List.of("usage:" + day + ":model"),
            Integer.toString(modelLimit),
            "1",
            reset(day))
        == 0;
  }
}
