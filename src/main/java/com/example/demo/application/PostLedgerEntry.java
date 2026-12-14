package com.example.demo.application;

import com.example.demo.domain.LedgerEntry;
import java.util.UUID;

/** Use case: append an entry. Replaying the same idempotency key returns
 *  the original row instead of inserting a duplicate (safe client
 *  retries). Rule violations raise
 *  {@link com.example.demo.domain.InvalidLedgerEntryException}. */
public interface PostLedgerEntry {

  LedgerEntry post(String userId, String direction, long amountCents,
      UUID idempotencyKey);
}
