package com.example.demo.adapters.web;

import com.example.demo.application.GetBalance;
import com.example.demo.application.GetRecentEntries;
import com.example.demo.application.PostLedgerEntry;
import com.example.demo.domain.InvalidLedgerEntryException;
import com.example.demo.domain.LedgerEntry;
import com.example.demo.domain.UserHash;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** HTTP adapter over the ledger use cases. Endpoints, DTOs and error
 *  semantics are unchanged from the pre-refactor controller (invalid
 *  input -> 400), except the 400 body now carries the violated domain
 *  rule's message explicitly. */
@RestController
@RequestMapping("/ledger")
public class LedgerController {

  private final PostLedgerEntry postLedgerEntry;
  private final GetBalance getBalance;
  private final GetRecentEntries getRecentEntries;

  public LedgerController(PostLedgerEntry postLedgerEntry, GetBalance getBalance,
      GetRecentEntries getRecentEntries) {
    this.postLedgerEntry = postLedgerEntry;
    this.getBalance = getBalance;
    this.getRecentEntries = getRecentEntries;
  }

  record PostEntryRequest(String userId, String direction, long amountCents, UUID idempotencyKey) {}

  record BalanceResponse(String userHash, long balanceCents) {}

  @PostMapping("/entries")
  LedgerEntry post(@RequestBody PostEntryRequest request) {
    return postLedgerEntry.post(request.userId(), request.direction(),
        request.amountCents(), request.idempotencyKey());
  }

  @GetMapping("/entries")
  List<LedgerEntry> entries(@RequestParam String userId,
      @RequestParam(defaultValue = "50") int limit) {
    return getRecentEntries.entries(userId, limit);
  }

  @GetMapping("/balance")
  BalanceResponse balance(@RequestParam String userId) {
    return new BalanceResponse(UserHash.of(userId), getBalance.balance(userId));
  }

  @ExceptionHandler(InvalidLedgerEntryException.class)
  ResponseEntity<Map<String, String>> handleInvalidEntry(
      InvalidLedgerEntryException exception) {
    return ResponseEntity.status(HttpStatus.BAD_REQUEST)
        .body(Map.of(exception.field(), exception.getMessage()));
  }
}
