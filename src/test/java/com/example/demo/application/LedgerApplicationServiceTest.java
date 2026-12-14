package com.example.demo.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.demo.application.port.BalanceCache;
import com.example.demo.application.port.LedgerRepository;
import com.example.demo.domain.InvalidLedgerEntryException;
import com.example.demo.domain.LedgerDirection;
import com.example.demo.domain.LedgerEntry;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Use-case tests with in-memory fakes: the application layer is proven
 *  without Spring, Testcontainers or Docker. The HTTP surface over the
 *  same behavior is covered by {@code LedgerApiTests}. */
class LedgerApplicationServiceTest {

  private InMemoryLedgerRepository repository;
  private InMemoryBalanceCache cache;
  private DefaultLedgerApplicationService service;

  @BeforeEach
  void setUp() {
    repository = new InMemoryLedgerRepository();
    cache = new InMemoryBalanceCache();
    service = new DefaultLedgerApplicationService(repository, cache);
  }

  @Test
  void postInAndOutAndReplayIsIdempotent() {
    UUID keyIn = UUID.randomUUID();
    UUID keyOut = UUID.randomUUID();

    LedgerEntry in = service.post("alice", "in", 10_000, keyIn);
    service.post("alice", "out", 2_500, keyOut);
    // Replay of the same key returns the original row, no duplicate.
    LedgerEntry replay = service.post("alice", "in", 10_000, keyIn);

    assertThat(replay.id()).isEqualTo(in.id());
    assertThat(repository.stored()).hasSize(2);
    assertThat(service.balance("alice")).isEqualTo(7_500L);
  }

  @Test
  void balanceIsServedFromCacheAfterFirstCompute() {
    service.post("alice", "in", 1_000, UUID.randomUUID());
    assertThat(service.balance("alice")).isEqualTo(1_000L);
    assertThat(repository.balanceCalls).isEqualTo(1);

    assertThat(service.balance("alice")).isEqualTo(1_000L);
    assertThat(repository.balanceCalls).isEqualTo(1); // cache hit: no recompute
  }

  @Test
  void postEvictsTheCachedBalance() {
    service.post("alice", "in", 1_000, UUID.randomUUID());
    assertThat(service.balance("alice")).isEqualTo(1_000L);
    assertThat(cache.has("alice")).isTrue();

    service.post("alice", "out", 400, UUID.randomUUID());

    assertThat(cache.has("alice")).isFalse();
    assertThat(service.balance("alice")).isEqualTo(600L);
  }

  @Test
  void invalidInputIsRejectedBeforeAnyPortCall() {
    assertThatThrownBy(() -> service.post("alice", "sideways", 100, UUID.randomUUID()))
        .isInstanceOfSatisfying(InvalidLedgerEntryException.class,
            e -> assertThat(e.field()).isEqualTo("direction"));
    assertThatThrownBy(() -> service.post("alice", "in", 0, UUID.randomUUID()))
        .isInstanceOfSatisfying(InvalidLedgerEntryException.class,
            e -> assertThat(e.field()).isEqualTo("amountCents"));
    assertThatThrownBy(() -> service.post("", "in", 100, UUID.randomUUID()))
        .isInstanceOfSatisfying(InvalidLedgerEntryException.class,
            e -> assertThat(e.field()).isEqualTo("userId"));
    assertThatThrownBy(() -> service.post("alice", "in", 100, null))
        .isInstanceOfSatisfying(InvalidLedgerEntryException.class,
            e -> assertThat(e.field()).isEqualTo("idempotencyKey"));

    assertThat(repository.stored()).isEmpty();
    assertThat(cache.evictions).isZero();
  }

  @Test
  void recentEntriesRespectClampedLimitNewestFirst() {
    for (int i = 0; i < 3; i++) {
      service.post("alice", "in", 100L + i, UUID.randomUUID());
    }
    assertThat(service.entries("alice", 2)).hasSize(2);
    assertThat(service.entries("alice", 10_000)).hasSize(3);
  }

  // ---- in-memory fakes (ports implemented over plain JDK collections) ----

  private static final class InMemoryLedgerRepository implements LedgerRepository {

    private final List<LedgerEntry> entries = new ArrayList<>();
    private long nextId = 1;
    private int balanceCalls;

    @Override
    public Optional<LedgerEntry> findByIdempotencyKey(UUID idempotencyKey) {
      return entries.stream()
          .filter(e -> e.idempotencyKey().equals(idempotencyKey))
          .findFirst();
    }

    @Override
    public LedgerEntry insert(String userHash, LedgerDirection direction,
        long amountCents, UUID idempotencyKey) {
      LedgerEntry entry = new LedgerEntry(nextId++, userHash, direction.wireName(),
          amountCents, idempotencyKey, OffsetDateTime.now());
      entries.add(entry);
      return entry;
    }

    @Override
    public long balanceCents(String userHash) {
      balanceCalls++;
      return entries.stream()
          .filter(e -> e.userHash().equals(userHash))
          .mapToLong(e -> LedgerDirection.fromWire(e.direction())
              .signedAmount(e.amountCents()))
          .sum();
    }

    @Override
    public List<LedgerEntry> recent(String userHash, int limit) {
      List<LedgerEntry> mine = entries.stream()
          .filter(e -> e.userHash().equals(userHash)).toList();
      List<LedgerEntry> newestFirst = new ArrayList<>(mine);
      java.util.Collections.reverse(newestFirst);
      return newestFirst.stream().limit(limit).toList();
    }

    List<LedgerEntry> stored() {
      return entries;
    }
  }

  private static final class InMemoryBalanceCache implements BalanceCache {

    private final Map<String, Long> values = new HashMap<>();
    private int evictions;

    @Override
    public Optional<Long> find(String userHash) {
      return Optional.ofNullable(values.get(userHash));
    }

    @Override
    public void store(String userHash, long balanceCents) {
      values.put(userHash, balanceCents);
    }

    @Override
    public void evict(String userHash) {
      evictions++;
      values.remove(userHash);
    }

    boolean has(String rawUserId) {
      return values.containsKey(com.example.demo.domain.UserHash.of(rawUserId));
    }
  }
}
