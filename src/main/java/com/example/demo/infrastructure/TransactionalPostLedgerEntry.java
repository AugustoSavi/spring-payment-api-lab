package com.example.demo.infrastructure;

import com.example.demo.application.PostLedgerEntry;
import com.example.demo.domain.LedgerEntry;
import java.util.UUID;
import org.springframework.transaction.support.TransactionTemplate;

/** Transaction boundary for the post use case (replaces the old
 *  {@code @Transactional} on {@code LedgerService#post}): the
 *  find-or-insert idempotency check runs in a single transaction, and
 *  the UNIQUE constraint on {@code idempotency_key} stays the backstop
 *  for concurrent duplicates. Kept in the infrastructure layer so the
 *  application package stays free of Spring annotations. */
final class TransactionalPostLedgerEntry implements PostLedgerEntry {

  private final PostLedgerEntry delegate;
  private final TransactionTemplate transactions;

  TransactionalPostLedgerEntry(PostLedgerEntry delegate,
      TransactionTemplate transactions) {
    this.delegate = delegate;
    this.transactions = transactions;
  }

  @Override
  public LedgerEntry post(String userId, String direction, long amountCents,
      UUID idempotencyKey) {
    return transactions.execute(status -> delegate.post(
        userId, direction, amountCents, idempotencyKey));
  }
}
