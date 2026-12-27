package com.meetmehta.insightflow.usage.internal;

import static com.meetmehta.insightflow.usage.api.UsageLimits.Admission.*;
import static org.assertj.core.api.Assertions.assertThat;

import com.meetmehta.insightflow.DatabaseTest;
import com.meetmehta.insightflow.usage.api.UsageLimits;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.IntStream;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;

class UsageLimitsTest extends DatabaseTest {
  @Autowired StringRedisTemplate redis;

  @AfterEach
  void clearUsage() {
    redis.delete(redis.keys("usage:*"));
  }

  @Test
  void concurrentQuestionsSpendBothBudgetsOrNeither() throws Exception {
    var limits = new UsageLimits(redis, true, 3000);
    var owner = UUID.randomUUID();
    try (var pool = Executors.newFixedThreadPool(8)) {
      var jobs =
          IntStream.range(0, 60)
              .mapToObj(i -> (Callable<UsageLimits.Admission>) () -> limits.question(owner))
              .toList();
      var results = new ArrayList<UsageLimits.Admission>();
      for (var future : pool.invokeAll(jobs)) results.add(future.get());
      assertThat(Collections.frequency(results, ALLOWED)).isEqualTo(50);
      assertThat(Collections.frequency(results, PERSONAL)).isEqualTo(10);
    }
    for (int i = 0; i < 200; i++) assertThat(limits.question(UUID.randomUUID())).isEqualTo(ALLOWED);
    assertThat(limits.question(UUID.randomUUID())).isEqualTo(SHARED);
    assertThat(redis.keys("usage:*")).hasSize(202).allMatch(key -> redis.getExpire(key) > 0);
  }

  @Test
  void modelBudgetSurvivesServiceRecreationAndBlocksNewAdmissions() {
    var limits = new UsageLimits(redis, true, 2);
    assertThat(limits.modelAttempt()).isTrue();
    assertThat(limits.modelAttempt()).isTrue();
    var recreated = new UsageLimits(redis, true, 2);
    assertThat(recreated.modelAttempt()).isFalse();
    assertThat(recreated.question(UUID.randomUUID())).isEqualTo(MODEL);
    var key = redis.keys("usage:*:model").iterator().next();
    assertThat(redis.getExpire(key)).isPositive();
    redis.expire(key, 0, TimeUnit.SECONDS);
    assertThat(limits.modelAttempt()).isTrue();
  }

  @Test
  void registrationsAreIsolatedAndOldAttemptsAgeOutIndividually() throws Exception {
    var gate = new RegistrationGate(redis);
    String ip = "192.0.2.1";
    for (int i = 0; i < 5; i++) assertThat(gate.check(ip).getStatusCode().value()).isEqualTo(204);
    assertThat(gate.check(ip).getStatusCode().value()).isEqualTo(429);
    var key = redis.keys("usage:registration:*").iterator().next();
    assertThat(key).doesNotContain(ip);
    assertThat(redis.getExpire(key)).isPositive();
    String first = redis.opsForZSet().range(key, 0, 0).iterator().next();
    redis.opsForZSet().add(key, first, 1);
    assertThat(gate.check(ip).getStatusCode().value()).isEqualTo(204);
    assertThat(gate.check(ip).getStatusCode().value()).isEqualTo(429);
    assertThat(gate.check("192.0.2.2").getStatusCode().value()).isEqualTo(204);
  }
}
