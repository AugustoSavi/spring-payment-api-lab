package com.example.demo.domain;

import java.time.OffsetDateTime;
import java.util.Objects;
import java.util.UUID;

/** One append-only ledger row. {@code amountCents} is always positive; the
 *  direction carries the sign ("in" adds, "out" subtracts — see
 *  {@link LedgerDirection}). The compact constructor enforces the same
 *  invariants as the DB CHECK constraints, so an invalid row cannot be
 *  represented in memory either. */
public record LedgerEntry(
    long id,
    String userHash,
    String direction,
    long amountCents,
    UUID idempotencyKey,
    OffsetDateTime createdAt) {

  public LedgerEntry {
    Objects.requireNonNull(userHash, "userHash");
    Objects.requireNonNull(idempotencyKey, "idempotencyKey");
    LedgerDirection.fromWire(direction);
    LedgerRules.requireAmountCents(amountCents);
  }
}
