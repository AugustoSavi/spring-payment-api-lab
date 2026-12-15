package com.example.demo.infrastructure.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Authenticates ledger requests with the {@code X-API-Key} header.
 *
 * <p>Only SHA-256 hashes of accepted keys are configured in the application;
 * the raw key presented by a client is hashed and compared in constant time
 * against every configured hash. A missing/invalid key — or a deployment
 * without any configured hash — fails closed with HTTP 401.
 */
public class ApiKeyAuthenticationFilter extends OncePerRequestFilter {

  public static final String API_KEY_HEADER = "X-API-Key";
  public static final String PRINCIPAL = "payment-api-client";
  public static final String AUTHORITY = "ROLE_PAYMENT_API";

  private final Set<String> apiKeyHashes;

  public ApiKeyAuthenticationFilter(String configuredHashes) {
    this(parseConfiguredHashes(configuredHashes));
  }

  ApiKeyAuthenticationFilter(Set<String> apiKeyHashes) {
    this.apiKeyHashes = Set.copyOf(apiKeyHashes);
  }

  @Override
  protected void doFilterInternal(HttpServletRequest request,
      HttpServletResponse response, FilterChain filterChain)
      throws ServletException, IOException {
    if (!isLedgerRequest(request)) {
      filterChain.doFilter(request, response);
      return;
    }

    if (!matches(request.getHeader(API_KEY_HEADER))) {
      reject(response);
      return;
    }

    var authentication = new UsernamePasswordAuthenticationToken(
        PRINCIPAL, null, List.of(new SimpleGrantedAuthority(AUTHORITY)));
    SecurityContextHolder.getContext().setAuthentication(authentication);
    try {
      filterChain.doFilter(request, response);
    } finally {
      SecurityContextHolder.clearContext();
    }
  }

  private boolean isLedgerRequest(HttpServletRequest request) {
    String path = request.getRequestURI();
    String contextPath = request.getContextPath();
    if (contextPath != null && !contextPath.isBlank() && path.startsWith(contextPath)) {
      path = path.substring(contextPath.length());
    }
    return "/ledger".equals(path) || path.startsWith("/ledger/");
  }

  private boolean matches(String presentedKey) {
    if (presentedKey == null || presentedKey.isBlank() || apiKeyHashes.isEmpty()) {
      return false;
    }

    String presentedHash = sha256Hex(presentedKey);
    boolean matches = false;
    for (String expectedHash : apiKeyHashes) {
      matches |= MessageDigest.isEqual(
          presentedHash.getBytes(StandardCharsets.UTF_8),
          expectedHash.getBytes(StandardCharsets.UTF_8));
    }
    return matches;
  }

  private void reject(HttpServletResponse response) throws IOException {
    response.setStatus(HttpStatus.UNAUTHORIZED.value());
    response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "ApiKey");
    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
    response.getWriter().write("{\"error\":\"invalid_api_key\"}");
  }

  static Set<String> parseConfiguredHashes(String configuredHashes) {
    if (configuredHashes == null || configuredHashes.isBlank()) {
      return Set.of();
    }
    return Arrays.stream(configuredHashes.split("[,\\s]+"))
        .map(value -> value.trim().toLowerCase(Locale.ROOT))
        .filter(ApiKeyAuthenticationFilter::isSha256Hex)
        .collect(java.util.stream.Collectors.toUnmodifiableSet());
  }

  private static boolean isSha256Hex(String value) {
    return value.length() == 64 && value.chars().allMatch(ch ->
        (ch >= '0' && ch <= '9') || (ch >= 'a' && ch <= 'f'));
  }

  private static String sha256Hex(String value) {
    try {
      byte[] digest = MessageDigest.getInstance("SHA-256")
          .digest(value.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(digest);
    } catch (NoSuchAlgorithmException exception) {
      throw new IllegalStateException("SHA-256 is not available", exception);
    }
  }
}
