package com.example.demo.adapters.persistence;

import com.example.demo.application.port.LedgerRepository;
import com.example.demo.domain.LedgerDirection;
import com.example.demo.domain.LedgerEntry;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** JDBC implementation of the {@link LedgerRepository} port (MariaDB).
 *  The difference from the old {@code LedgerRepository} is only the
 *  signature: it now takes the domain {@link LedgerDirection} instead of
 *  the raw wire string. The SQL is unchanged. */
@Repository
public class JdbcLedgerRepository implements LedgerRepository {

  private final JdbcTemplate jdbc;

  public JdbcLedgerRepository(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Optional<LedgerEntry> findByIdempotencyKey(UUID key) {
    return jdbc.query(
            "SELECT id, user_hash, direction, amount_cents, idempotency_key, created_at"
                + " FROM ledger_entries WHERE idempotency_key = ?",
            this::row, key.toString())
        .stream()
        .findFirst();
  }

  @Override
  public LedgerEntry insert(String userHash, LedgerDirection direction,
      long amountCents, UUID key) {
    return jdbc.queryForObject(
        "INSERT INTO ledger_entries (user_hash, direction, amount_cents, idempotency_key)"
            + " VALUES (?, ?, ?, ?) RETURNING id, user_hash, direction, amount_cents,"
            + " idempotency_key, created_at",
        this::row, userHash, direction.wireName(), amountCents, key.toString());
  }

  @Override
  public long balanceCents(String userHash) {
    Long balance = jdbc.queryForObject(
        "SELECT COALESCE(SUM(CASE WHEN direction = 'in' THEN amount_cents"
            + " ELSE -amount_cents END), 0) FROM ledger_entries WHERE user_hash = ?",
        Long.class, userHash);
    return balance == null ? 0L : balance;
  }

  @Override
  public List<LedgerEntry> recent(String userHash, int limit) {
    return jdbc.query(
        "SELECT id, user_hash, direction, amount_cents, idempotency_key, created_at"
            + " FROM ledger_entries WHERE user_hash = ?"
            + " ORDER BY created_at DESC, id DESC LIMIT ?",
        this::row, userHash, limit);
  }

  private LedgerEntry row(ResultSet rs, int rowNum) throws SQLException {
    return new LedgerEntry(
        rs.getLong("id"),
        rs.getString("user_hash"),
        rs.getString("direction"),
        rs.getLong("amount_cents"),
        UUID.fromString(rs.getString("idempotency_key")),
        rs.getTimestamp("created_at").toInstant().atOffset(ZoneOffset.UTC));
  }
}
