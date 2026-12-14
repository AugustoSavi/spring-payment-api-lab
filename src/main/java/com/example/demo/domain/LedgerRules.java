package com.example.demo.domain;

import java.util.UUID;

/** Domain invariants of a ledger entry, enforced before any persistence.
 *  Pure: no framework types, so the rules are unit-testable without
 *  Spring, JDBC or containers. */
public final class LedgerRules {

  private LedgerRules() {}

  public static void requireUserId(String userId) {
    if (userId == null || userId.isBlank()) {
      throw new InvalidLedgerEntryException("userId", "userId is required");
    }
  }

  public static void requireAmountCents(long amountCents) {
    if (amountCents <= 0) {
      throw new InvalidLedgerEntryException(
          "amountCents", "amountCents must be > 0");
    }
  }

  public static UUID requireIdempotencyKey(UUID idempotencyKey) {
    if (idempotencyKey == null) {
      throw new InvalidLedgerEntryException(
          "idempotencyKey", "idempotencyKey is required");
    }
    return idempotencyKey;
  }

  /** Listing bound: at least 1, at most 500 entries. */
  public static int clampEntriesLimit(int limit) {
    return Math.max(1, Math.min(limit, 500));
  }
}
