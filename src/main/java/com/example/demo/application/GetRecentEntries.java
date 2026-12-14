package com.example.demo.application;

import com.example.demo.domain.LedgerEntry;
import java.util.List;

/** Use case: most recent entries of a user, newest first. */
public interface GetRecentEntries {

  List<LedgerEntry> entries(String userId, int limit);
}
