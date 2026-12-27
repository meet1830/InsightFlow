package com.meetmehta.insightflow.analytics.internal;

import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.annotation.*;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration(proxyBeanMethods = false)
class AnalyticsConfiguration {
  @Value("${analytics.synthetic:false}")
  private boolean synthetic;

  // Leave unqualified injection and Boot's JPA and Flyway defaults on the application pool.
  @Bean(defaultCandidate = false)
  HikariDataSource analyticsPool(
      @Value("${analytics.url}") String url,
      @Value("${analytics.username}") String username,
      @Value("${analytics.password}") String password) {
    var pool = new HikariDataSource();
    pool.setPoolName("analytics");
    pool.setJdbcUrl(url);
    pool.setUsername(username);
    pool.setPassword(password);
    pool.setMaximumPoolSize(4);
    pool.setMinimumIdle(0);
    pool.setConnectionTimeout(5000);
    // PostgreSQL resolves comparisons of local timestamps to instants in the session zone.
    // A UTC Docker host must see the same portfolio day boundaries as a local JVM.
    if (synthetic) pool.setConnectionInitSql("SET TIME ZONE 'Asia/Kolkata'");
    pool.setReadOnly(true);
    return pool;
  }

  @Bean(defaultCandidate = false)
  JdbcTemplate analyticsJdbc(@Qualifier("analyticsPool") HikariDataSource pool) {
    return new JdbcTemplate(pool);
  }
}
