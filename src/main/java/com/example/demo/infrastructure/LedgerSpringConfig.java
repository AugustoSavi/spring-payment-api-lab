package com.example.demo.infrastructure;

import com.example.demo.application.DefaultLedgerApplicationService;
import com.example.demo.application.GetBalance;
import com.example.demo.application.GetRecentEntries;
import com.example.demo.application.PostLedgerEntry;
import com.example.demo.application.port.BalanceCache;
import com.example.demo.application.port.LedgerRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Composition root of the ledger module: the only place that wires
 *  ports to adapters and exposes the application use cases.
 *
 *  <p>Splitting the three use cases into separate beans keeps each
 *  consumer depending on the narrowest interface it needs. Each bean
 *  builds its own stateless {@link DefaultLedgerApplicationService}
 *  from the ports (deliberately <em>not</em> a bean of the concrete
 *  class — that would make the concrete type ambiguous for injection
 *  alongside the interface beans). */
@Configuration
public class LedgerSpringConfig {

  @Bean
  PostLedgerEntry postLedgerEntry(LedgerRepository repository,
      BalanceCache balanceCache, PlatformTransactionManager transactionManager) {
    return new TransactionalPostLedgerEntry(
        new DefaultLedgerApplicationService(repository, balanceCache),
        new TransactionTemplate(transactionManager));
  }

  @Bean
  GetBalance getBalance(LedgerRepository repository, BalanceCache balanceCache) {
    return new DefaultLedgerApplicationService(repository, balanceCache);
  }

  @Bean
  GetRecentEntries getRecentEntries(LedgerRepository repository,
      BalanceCache balanceCache) {
    return new DefaultLedgerApplicationService(repository, balanceCache);
  }
}
