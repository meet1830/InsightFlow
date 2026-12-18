package com.meetmehta.insightflow.analytics.internal;

import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.simple.JdbcClient;

@Configuration
class AnalyticsConfiguration {
  @Bean(defaultCandidate = false)
  HikariDataSource analyticsDataSource(
      @Value("${ANALYTICS_URL:jdbc:postgresql://127.0.0.1:55432/analytics}") String url,
      @Value("${ANALYTICS_PASSWORD:}") String password,
      @Value("${ANALYTICS_POOL_SIZE:3}") int poolSize) {
    var pool = new HikariDataSource();
    pool.setJdbcUrl(url);
    pool.setUsername("analytics_reader");
    pool.setPassword(password);
    pool.setReadOnly(true);
    pool.setMaximumPoolSize(poolSize);
    pool.setMinimumIdle(0);
    pool.setConnectionTimeout(4000);
    pool.setInitializationFailTimeout(-1);
    pool.addDataSourceProperty("connectTimeout", "3");
    pool.addDataSourceProperty("socketTimeout", "5");
    return pool;
  }

  @Bean
  PostgresDiscovery discovery(
      @Qualifier("analyticsDataSource") HikariDataSource analyticsDataSource) {
    return new PostgresDiscovery(JdbcClient.create(analyticsDataSource));
  }
}
