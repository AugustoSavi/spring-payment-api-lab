package com.example.demo.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.OffsetDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Pure domain tests: no Spring, no containers. The rules that guard a
 *  ledger entry are proven here in milliseconds; the integration tests
 *  ({@code LedgerApiTests}) only check the HTTP surface over them. */
class LedgerRulesTest {

  @Test
  void directionParsesWireNamesAndCarriesSign() {
    assertThat(LedgerDirection.fromWire("in")).isEqualTo(LedgerDirection.IN);
    assertThat(LedgerDirection.fromWire("out")).isEqualTo(LedgerDirection.OUT);
    assertThat(LedgerDirection.IN.sign()).isEqualTo(1);
    assertThat(LedgerDirection.OUT.sign()).isEqualTo(-1);
    assertThat(LedgerDirection.IN.signedAmount(250)).isEqualTo(250L);
    assertThat(LedgerDirection.OUT.signedAmount(250)).isEqualTo(-250L);
  }

  @Test
  void directionRejectsAnythingElse() {
    assertThatThrownBy(() -> LedgerDirection.fromWire("sideways"))
        .isInstanceOf(InvalidLedgerEntryException.class)
        .hasFieldOrPropertyWithValue("field", "direction");
    assertThatThrownBy(() -> LedgerDirection.fromWire(null))
        .isInstanceOf(InvalidLedgerEntryException.class);
  }

  @Test
  void userIdMustBePresent() {
    LedgerRules.requireUserId("alice");
    assertThatThrownBy(() -> LedgerRules.requireUserId(null))
        .isInstanceOfSatisfying(InvalidLedgerEntryException.class,
            e -> assertThat(e.field()).isEqualTo("userId"));
    assertThatThrownBy(() -> LedgerRules.requireUserId("  "))
        .isInstanceOf(InvalidLedgerEntryException.class);
  }

  @Test
  void amountMustBePositive() {
    LedgerRules.requireAmountCents(1);
    assertThatThrownBy(() -> LedgerRules.requireAmountCents(0))
        .isInstanceOf(InvalidLedgerEntryException.class);
    assertThatThrownBy(() -> LedgerRules.requireAmountCents(-100))
        .isInstanceOf(InvalidLedgerEntryException.class);
  }

  @Test
  void idempotencyKeyMustBePresent() {
    UUID key = UUID.randomUUID();
    assertThat(LedgerRules.requireIdempotencyKey(key)).isEqualTo(key);
    assertThatThrownBy(() -> LedgerRules.requireIdempotencyKey(null))
        .isInstanceOf(InvalidLedgerEntryException.class);
  }

  @Test
  void entriesLimitIsClampedToOneToFiveHundred() {
    assertThat(LedgerRules.clampEntriesLimit(0)).isEqualTo(1);
    assertThat(LedgerRules.clampEntriesLimit(-3)).isEqualTo(1);
    assertThat(LedgerRules.clampEntriesLimit(50)).isEqualTo(50);
    assertThat(LedgerRules.clampEntriesLimit(501)).isEqualTo(500);
  }

  @Test
  void ledgerEntryRecordEnforcesInvariantsInMemory() {
    UUID key = UUID.randomUUID();
    var ok = new LedgerEntry(1L, UserHash.of("alice"), "in", 100L, key,
        OffsetDateTime.now());
    assertThat(ok.direction()).isEqualTo("in");
    assertThat(ok.amountCents()).isEqualTo(100L);

    assertThatThrownBy(() -> new LedgerEntry(2L, UserHash.of("alice"), "out",
        0L, key, OffsetDateTime.now()))
        .isInstanceOf(InvalidLedgerEntryException.class);
    assertThatThrownBy(() -> new LedgerEntry(3L, UserHash.of("alice"),
        "sideways", 100L, key, OffsetDateTime.now()))
        .isInstanceOf(InvalidLedgerEntryException.class);
  }

  @Test
  void userHashIsDeterministicSha256Hex() {
    assertThat(UserHash.of("alice")).isEqualTo(UserHash.of("alice"));
    assertThat(UserHash.of("alice")).hasSize(64);
    assertThat(UserHash.of("bob")).isNotEqualTo(UserHash.of("alice"));
  }
}
