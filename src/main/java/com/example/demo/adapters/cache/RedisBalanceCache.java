package com.example.demo.adapters.cache;

import com.example.demo.application.port.BalanceCache;
import java.time.Duration;
import java.util.Optional;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/** Redis implementation of the {@link BalanceCache} port. This is where
 *  the 30s TTL policy lives (moved from the old {@code LedgerService}). */
@Component
public class RedisBalanceCache implements BalanceCache {

  private static final Duration BALANCE_TTL = Duration.ofSeconds(30);

  private final StringRedisTemplate redis;

  public RedisBalanceCache(StringRedisTemplate redis) {
    this.redis = redis;
  }

  @Override
  public Optional<Long> find(String userHash) {
    String cached = redis.opsForValue().get(balanceKey(userHash));
    return cached == null ? Optional.empty() : Optional.of(Long.parseLong(cached));
  }

  @Override
  public void store(String userHash, long balanceCents) {
    redis.opsForValue().set(
        balanceKey(userHash), Long.toString(balanceCents), BALANCE_TTL);
  }

  @Override
  public void evict(String userHash) {
    redis.delete(balanceKey(userHash));
  }

  private static String balanceKey(String userHash) {
    return "balance:" + userHash;
  }
}
