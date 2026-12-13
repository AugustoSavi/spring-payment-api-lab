package com.example.demo.ledger;

import java.time.OffsetDateTime;
import java.util.UUID;

/** One append-only ledger row. {@code amountCents} is always positive; the
 *  direction carries the sign. */
public record LedgerEntry(
    long id,
    String userHash,
    String direction,
    long amountCents,
    UUID idempotencyKey,
    OffsetDateTime createdAt) {}
