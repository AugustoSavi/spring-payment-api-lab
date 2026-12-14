package com.example.demo.application;

/** Use case: current balance of a user (cache-aside over the ledger). */
public interface GetBalance {

  long balance(String userId);
}
