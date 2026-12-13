package com.example.demo.ledger;

import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/ledger")
class LedgerController {

  private final LedgerService service;

  LedgerController(LedgerService service) {
    this.service = service;
  }

  record PostEntryRequest(String userId, String direction, long amountCents, UUID idempotencyKey) {}

  record BalanceResponse(String userHash, long balanceCents) {}

  @PostMapping("/entries")
  LedgerEntry post(@RequestBody PostEntryRequest request) {
    return service.post(request.userId(), request.direction(), request.amountCents(),
        request.idempotencyKey());
  }

  @GetMapping("/entries")
  List<LedgerEntry> entries(@RequestParam String userId,
      @RequestParam(defaultValue = "50") int limit) {
    return service.entries(userId, limit);
  }

  @GetMapping("/balance")
  BalanceResponse balance(@RequestParam String userId) {
    return new BalanceResponse(UserHash.of(userId), service.balance(userId));
  }
}
