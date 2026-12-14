package com.example.demo.application.port;

import java.util.Optional;

/** Outbound port to the balance cache. Implemented by the Redis adapter
 *  ({@code adapters.cache}); the TTL policy lives in the adapter. */
public interface BalanceCache {

  Optional<Long> find(String userHash);

  void store(String userHash, long balanceCents);

  void evict(String userHash);
}
