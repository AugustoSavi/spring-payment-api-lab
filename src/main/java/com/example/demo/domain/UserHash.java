package com.example.demo.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** The ledger only ever stores/compares users by SHA-256 hex of their id. */
public final class UserHash {

  private UserHash() {}

  public static String of(String userId) {
    try {
      byte[] digest = MessageDigest.getInstance("SHA-256")
          .digest(userId.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(digest);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 unavailable", e);
    }
  }
}
