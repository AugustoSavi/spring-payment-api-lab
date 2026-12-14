package com.example.demo.domain;

/** Ledger direction: {@code amountCents} is always positive and the
 *  direction carries the sign of its effect on the balance. */
public enum LedgerDirection {
  IN("in"),
  OUT("out");

  private final String wireName;

  LedgerDirection(String wireName) {
    this.wireName = wireName;
  }

  public String wireName() {
    return wireName;
  }

  /** +1 for a credit ({@code in}), -1 for a debit ({@code out}). */
  public int sign() {
    return this == IN ? 1 : -1;
  }

  /** Signed effect of an amount on the owner's balance. */
  public long signedAmount(long amountCents) {
    return sign() * amountCents;
  }

  public static LedgerDirection fromWire(String value) {
    for (LedgerDirection direction : values()) {
      if (direction.wireName.equals(value)) {
        return direction;
      }
    }
    throw new InvalidLedgerEntryException(
        "direction", "direction must be in|out");
  }
}
