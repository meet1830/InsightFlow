package com.meetmehta.insightflow.usage.internal;

import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@ConditionalOnProperty(name = "usage.enabled", havingValue = "true")
class RegistrationGate {
  private final StringRedisTemplate redis;

  RegistrationGate(StringRedisTemplate redis) {
    this.redis = redis;
  }

  private static final DefaultRedisScript<Long> REGISTER =
      new DefaultRedisScript<>(
          """
      local time=redis.call('TIME')
      local now=time[1]*1000000+time[2]
      redis.call('ZREMRANGEBYSCORE',KEYS[1],'-inf',now-3600000000)
      if redis.call('ZCARD',KEYS[1]) >= 5 then return 0 end
      redis.call('ZADD',KEYS[1],now,ARGV[1])
      redis.call('EXPIRE',KEYS[1],3600)
      return 1
      """,
          Long.class);

  // Only Caddy can reach this route from the public network. It replaces the header.
  @GetMapping("/internal/registration")
  ResponseEntity<String> check(@RequestHeader("X-Registration-IP") String address)
      throws java.security.NoSuchAlgorithmException {
    var digest = java.security.MessageDigest.getInstance("SHA-256");
    String key =
        "usage:registration:"
            + HexFormat.of().formatHex(digest.digest(address.getBytes(StandardCharsets.UTF_8)));
    try {
      if (redis.execute(REGISTER, List.of(key), UUID.randomUUID().toString()) == 1)
        return ResponseEntity.noContent().build();
      return ResponseEntity.status(429)
          .body("Too many registration attempts. Try again in an hour.");
    } catch (DataAccessException unavailable) {
      return ResponseEntity.status(503).body("Registration temporarily unavailable.");
    }
  }
}
