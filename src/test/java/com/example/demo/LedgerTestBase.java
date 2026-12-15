package com.example.demo;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.MariaDBContainer;
import org.testcontainers.containers.wait.strategy.Wait;

/**
 * Real MariaDB + Redis for every @SpringBootTest in this repo: the app
 * refuses to boot without a reachable datasource and Redis, so the
 * ping/contract tests run against the same infrastructure as production.
 * Containers are static and shared across test classes in the JVM.
 *
 * <p>The schema is no longer managed by Flyway in this repo (canonical DDL
 * lives in ddl-dml-payment-api-lab, applied externally in k3s). For tests
 * only, the same DDL is applied here directly via JDBC right after the
 * container starts — keep it in sync with
 * {@code db/migration/V1__ledger_entries.sql} there.
 */
abstract class LedgerTestBase {

  // Test-only credentials (containers are disposable and never leave the JVM).
  static final String TEST_API_KEY = "test-api-key-for-local-tests";
  static final String TEST_API_KEY_SHA256 =
      "4886ea57c0cf43aee0f009564ad3153b2c32b4e67dfeb8bf12ba569f67784c4b";
  static final String TEST_REDIS_PASSWORD = "test-redis-password";

  static final MariaDBContainer<?> MARIADB =
      new MariaDBContainer<>("mariadb:11")
          .withDatabaseName("payment")
          .withUsername("payment")
          .withPassword("payment");

  static final GenericContainer<?> REDIS =
      new GenericContainer<>("redis:7-alpine")
          .withExposedPorts(6379)
          .withCommand(
              "--requirepass", TEST_REDIS_PASSWORD,
              "--save", "",
              "--appendonly", "no",
              "--protected-mode", "no")
          .waitingFor(Wait.forListeningPort());

  // Mirror of ddl-dml-payment-api-lab/db/migration/V1__ledger_entries.sql
  // (test containers start from an empty database and there is no Flyway).
  private static final String LEDGER_DDL = """
      CREATE TABLE IF NOT EXISTS ledger_entries (
          id              BIGINT NOT NULL AUTO_INCREMENT,
          user_hash       CHAR(64) NOT NULL,
          direction       VARCHAR(16) NOT NULL,
          amount_cents    BIGINT NOT NULL,
          idempotency_key CHAR(36) NOT NULL,
          created_at      TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
          PRIMARY KEY (id),
          CONSTRAINT chk_ledger_direction CHECK (direction IN ('in', 'out')),
          CONSTRAINT chk_ledger_amount CHECK (amount_cents > 0),
          CONSTRAINT uq_ledger_idempotency UNIQUE (idempotency_key),
          INDEX idx_ledger_user_created (user_hash, created_at DESC, id DESC)
      )
      """;

  static {
    MARIADB.start();
    REDIS.start();
    applySchema();
  }

  private static void applySchema() {
    try (Connection conn = DriverManager.getConnection(
            MARIADB.getJdbcUrl(), MARIADB.getUsername(), MARIADB.getPassword());
        Statement stmt = conn.createStatement()) {
      stmt.execute(LEDGER_DDL);
    } catch (Exception e) {
      throw new IllegalStateException("failed to apply ledger DDL to test MariaDB", e);
    }
  }

  @DynamicPropertySource
  static void containerProperties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", MARIADB::getJdbcUrl);
    registry.add("spring.datasource.username", MARIADB::getUsername);
    registry.add("spring.datasource.password", MARIADB::getPassword);
    registry.add("spring.data.redis.host", REDIS::getHost);
    registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
    registry.add("spring.data.redis.password", () -> TEST_REDIS_PASSWORD);
    registry.add("payment.security.api-key-sha256", () -> TEST_API_KEY_SHA256);
  }
}
