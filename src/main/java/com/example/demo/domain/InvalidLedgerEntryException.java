package com.example.demo.domain;

/** Business-rule violation on a ledger entry (invalid user, direction, amount
 *  or idempotency key). The web adapter maps it to HTTP 400. */
public final class InvalidLedgerEntryException extends RuntimeException {

  private final String field;

  public InvalidLedgerEntryException(String field, String message) {
    super(message);
    this.field = field;
  }

  public String field() {
    return field;
  }
}
