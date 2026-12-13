package com.example.demo.ledger;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
class LedgerService {

  private static final Duration BALANCE_TTL = Duration.ofSeconds(30);

  private final LedgerRepository repository;
  private final StringRedisTemplate redis;

  LedgerService(LedgerRepository repository, StringRedisTemplate redis) {
    this.repository = repository;
    this.redis = redis;
  }

  /**
   * Appends an entry. Replaying the same idempotency key returns the original
   * row instead of inserting a duplicate (safe client retries).
   */
  @Transactional
  LedgerEntry post(String userId, String direction, long amountCents, UUID idempotencyKey) {
    if (userId == null || userId.isBlank()) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "userId is required");
    }
    if (!"in".equals(direction) && !"out".equals(direction)) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "direction must be in|out");
    }
    if (amountCents <= 0) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "amountCents must be > 0");
    }
    if (idempotencyKey == null) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "idempotencyKey is required");
    }
    String userHash = UserHash.of(userId);
    LedgerEntry entry = repository.findByIdempotencyKey(idempotencyKey)
        .orElseGet(() -> repository.insert(userHash, direction, amountCents, idempotencyKey));
    redis.delete(balanceKey(userHash));
    return entry;
  }

  long balance(String userId) {
    String userHash = UserHash.of(userId);
    String cached = redis.opsForValue().get(balanceKey(userHash));
    if (cached != null) {
      return Long.parseLong(cached);
    }
    long balance = repository.balanceCents(userHash);
    redis.opsForValue().set(balanceKey(userHash), Long.toString(balance), BALANCE_TTL);
    return balance;
  }

  List<LedgerEntry> entries(String userId, int limit) {
    int safeLimit = Math.max(1, Math.min(limit, 500));
    return repository.recent(UserHash.of(userId), safeLimit);
  }

  private static String balanceKey(String userHash) {
    return "balance:" + userHash;
  }
}
