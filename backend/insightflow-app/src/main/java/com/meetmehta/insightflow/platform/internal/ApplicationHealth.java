package com.meetmehta.insightflow.platform.internal;

import javax.sql.DataSource;
import org.springframework.boot.jdbc.health.DataSourceHealthIndicator;
import org.springframework.context.annotation.*;

@Configuration
class ApplicationHealth {
  @Bean
  DataSourceHealthIndicator applicationDatabase(DataSource dataSource) {
    return new DataSourceHealthIndicator(dataSource);
  }
}
