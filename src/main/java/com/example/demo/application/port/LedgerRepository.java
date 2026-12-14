package com.example.demo.application.port;

import com.example.demo.domain.LedgerDirection;
import com.example.demo.domain.LedgerEntry;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Outbound port to the ledger store. Implemented by the persistence
 *  adapter ({@code adapters.persistence}); the application layer only
 *  knows this contract, never SQL/JDBC. */
public interface LedgerRepository {

  Optional<LedgerEntry> findByIdempotencyKey(UUID idempotencyKey);

  LedgerEntry insert(String userHash, LedgerDirection direction,
      long amountCents, UUID idempotencyKey);

  /** Signed sum over every entry of the user (may be negative). */
  long balanceCents(String userHash);

  List<LedgerEntry> recent(String userHash, int limit);
}
