package com.example.demo;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.MariaDBContainer;
import org.testcontainers.containers.wait.strategy.Wait;

/**
 * Real MariaDB + Redis for every @SpringBootTest in this repo: the app
 * refuses to boot without a reachable datasource (Flyway) and Redis, so the
 * ping/contract tests run against the same infrastructure as production.
 * Containers are static and shared across test classes in the JVM.
 */
abstract class LedgerTestBase {

  static final MariaDBContainer<?> POSTGRES =
      new MariaDBContainer<>("mariadb:11")
          .withDatabaseName("payment")
          .withUsername("payment")
          .withPassword("payment");

  static final GenericContainer<?> REDIS =
      new GenericContainer<>("redis:7-alpine")
          .withExposedPorts(6379)
          .waitingFor(Wait.forListeningPort());

  static {
    POSTGRES.start();
    REDIS.start();
  }

  @DynamicPropertySource
  static void containerProperties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
    registry.add("spring.data.redis.host", REDIS::getHost);
    registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
  }

  /** For tests that boot the app manually (Karate): system properties have
   *  the highest precedence in SpringApplication.run(). */
  static void exposeAsSystemProperties() {
    System.setProperty("spring.datasource.url", POSTGRES.getJdbcUrl());
    System.setProperty("spring.datasource.username", POSTGRES.getUsername());
    System.setProperty("spring.datasource.password", POSTGRES.getPassword());
    System.setProperty("spring.data.redis.host", REDIS.getHost());
    System.setProperty("spring.data.redis.port", String.valueOf(REDIS.getMappedPort(6379)));
  }
}
