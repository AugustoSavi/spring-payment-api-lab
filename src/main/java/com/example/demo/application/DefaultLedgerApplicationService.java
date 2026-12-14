package com.example.demo.application;

import com.example.demo.application.port.BalanceCache;
import com.example.demo.application.port.LedgerRepository;
import com.example.demo.domain.LedgerDirection;
import com.example.demo.domain.LedgerEntry;
import com.example.demo.domain.LedgerRules;
import com.example.demo.domain.UserHash;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Orchestration of the ledger use cases over the outbound ports. No
 *  framework annotations here — {@code infrastructure.LedgerSpringConfig}
 *  registers this class as a Spring bean, which keeps the application
 *  layer testable with plain fakes (see {@code LedgerApplicationServiceTest}).
 *
 *  <p>Behavior contract (unchanged from the pre-refactor service): the
 *  direction is the wire string {@code in|out}; the replay of an
 *  idempotency key returns the original row; every post evicts the
 *  cached balance; the listing limit is clamped by the domain rule. */
public final class DefaultLedgerApplicationService
    implements PostLedgerEntry, GetBalance, GetRecentEntries {

  private static final Logger log =
      LoggerFactory.getLogger(DefaultLedgerApplicationService.class);

  private final LedgerRepository repository;
  private final BalanceCache balanceCache;

  public DefaultLedgerApplicationService(
      LedgerRepository repository, BalanceCache balanceCache) {
    this.repository = repository;
    this.balanceCache = balanceCache;
  }

  @Override
  public LedgerEntry post(String userId, String direction, long amountCents,
      UUID idempotencyKey) {
    LedgerRules.requireUserId(userId);
    LedgerDirection parsed = LedgerDirection.fromWire(direction);
    LedgerRules.requireAmountCents(amountCents);
    LedgerRules.requireIdempotencyKey(idempotencyKey);
    String userHash = UserHash.of(userId);
    LedgerEntry entry = repository.findByIdempotencyKey(idempotencyKey)
        .orElseGet(() -> repository.insert(
            userHash, parsed, amountCents, idempotencyKey));
    balanceCache.evict(userHash);
    // Structured log (correlationId/trace_id come from the MDC via
    // CorrelationIdFilter + the OTel agent). Hash/key only — never the
    // raw userId, which the ledger must not persist or log.
    log.info("ledger entry posted id={} userHash={} direction={} amountCents={} "
        + "idempotencyKey={}", entry.id(), userHash, parsed.wireName(),
        amountCents, idempotencyKey);
    return entry;
  }

  @Override
  public long balance(String userId) {
    LedgerRules.requireUserId(userId);
    String userHash = UserHash.of(userId);
    Optional<Long> cached = balanceCache.find(userHash);
    if (cached.isPresent()) {
      return cached.get();
    }
    long balance = repository.balanceCents(userHash);
    balanceCache.store(userHash, balance);
    return balance;
  }

  @Override
  public List<LedgerEntry> entries(String userId, int limit) {
    LedgerRules.requireUserId(userId);
    return repository.recent(
        UserHash.of(userId), LedgerRules.clampEntriesLimit(limit));
  }
}
