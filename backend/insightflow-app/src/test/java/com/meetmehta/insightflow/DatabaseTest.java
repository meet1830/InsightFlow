package com.meetmehta.insightflow;

import java.time.Duration;
import org.springframework.boot.test.context.*;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.*;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.MountableFile;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("demo")
@AutoConfigureMockMvc
@Import(DatabaseTest.Database.class)
public abstract class DatabaseTest {
  @TestConfiguration(proxyBeanMethods = false)
  static class Database {
    @Bean
    GenericContainer<?> postgres() {
      return new GenericContainer<>("postgres:17-alpine")
          .withEnv("POSTGRES_USER", "insightflow")
          .withEnv("POSTGRES_PASSWORD", "test-admin")
          .withExposedPorts(5432)
          // TCP skips the socket-only initialization server. Flyway needs a working query.
          .waitingFor(
              Wait.forSuccessfulCommand(
                      "PGPASSWORD=\"$POSTGRES_PASSWORD\" psql -X -w -h 127.0.0.1"
                          + " -U insightflow -d insightflow -c 'SELECT 1'")
                  .withStartupTimeout(Duration.ofSeconds(60)))
          .withCopyFileToContainer(MountableFile.forHostPath("../../infra/analytics"), "/fixtures")
          .withCopyFileToContainer(
              MountableFile.forHostPath("../../infra/analytics/setup.sql"),
              "/docker-entrypoint-initdb.d/setup.sql");
    }

    @Bean
    DynamicPropertyRegistrar databaseUrls(GenericContainer<?> postgres) {
      String base = "jdbc:postgresql://" + postgres.getHost() + ":" + postgres.getMappedPort(5432);
      return registry -> {
        registry.add("spring.datasource.url", () -> base + "/insightflow");
        registry.add("analytics.url", () -> base + "/insightflow_analytics");
      };
    }

    @Bean
    @ServiceConnection(name = "redis")
    GenericContainer<?> redis() {
      return new GenericContainer<>("redis:7.4-alpine").withExposedPorts(6379);
    }
  }
}
