package com.example.demo.infrastructure.security;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.FilterChain;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

class ApiKeyAuthenticationFilterTest {

  private static final String KEY_HASH =
      "4886EA57C0CF43AEE0F009564AD3153B2C32B4E67DFEB8BF12BA569F67784C4B";

  @Test
  void acceptsConfiguredHashAndAuthenticatesLedgerRequest() throws Exception {
    var filter = new ApiKeyAuthenticationFilter(KEY_HASH);
    var request = ledgerRequest();
    request.addHeader(ApiKeyAuthenticationFilter.API_KEY_HEADER,
        "test-api-key-for-local-tests");
    var response = new MockHttpServletResponse();
    var chainCalled = new AtomicBoolean();
    var principal = new AtomicReference<String>();
    FilterChain chain = (req, res) -> {
      chainCalled.set(true);
      Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
      principal.set(authentication == null ? null : authentication.getName());
    };

    filter.doFilter(request, response, chain);

    assertThat(chainCalled).isTrue();
    assertThat(principal).hasValue(ApiKeyAuthenticationFilter.PRINCIPAL);
    assertThat(response.getStatus()).isEqualTo(200);
    assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
  }

  @Test
  void rejectsMissingAndWrongKeysWith401() throws Exception {
    var filter = new ApiKeyAuthenticationFilter(KEY_HASH);

    var missingResponse = new MockHttpServletResponse();
    filter.doFilter(ledgerRequest(), missingResponse, (req, res) -> {
      throw new AssertionError("chain must not be called");
    });
    assertThat(missingResponse.getStatus()).isEqualTo(401);
    assertThat(missingResponse.getHeader("WWW-Authenticate")).isEqualTo("ApiKey");
    assertThat(missingResponse.getContentAsString()).contains("invalid_api_key");

    var wrongRequest = ledgerRequest();
    wrongRequest.addHeader(ApiKeyAuthenticationFilter.API_KEY_HEADER, "wrong-key");
    var wrongResponse = new MockHttpServletResponse();
    filter.doFilter(wrongRequest, wrongResponse, (req, res) -> {
      throw new AssertionError("chain must not be called");
    });
    assertThat(wrongResponse.getStatus()).isEqualTo(401);
  }

  @Test
  void nonLedgerRequestsPassThroughWithoutAuthentication() throws Exception {
    var filter = new ApiKeyAuthenticationFilter(KEY_HASH);
    var request = new MockHttpServletRequest("GET", "/ping");
    var response = new MockHttpServletResponse();
    var chainCalled = new AtomicBoolean();

    filter.doFilter(request, response, (req, res) -> chainCalled.set(true));

    assertThat(chainCalled).isTrue();
    assertThat(response.getStatus()).isEqualTo(200);
  }

  @Test
  void parsesOnlyWellFormedHashesCaseInsensitively() {
    assertThat(ApiKeyAuthenticationFilter.parseConfiguredHashes(
        " " + KEY_HASH + ", not-a-hash\n" + "0".repeat(64) + " "))
        .containsExactlyInAnyOrder(
            KEY_HASH.toLowerCase(java.util.Locale.ROOT), "0".repeat(64));
    assertThat(ApiKeyAuthenticationFilter.parseConfiguredHashes("")).isEmpty();
    assertThat(ApiKeyAuthenticationFilter.parseConfiguredHashes(null)).isEmpty();
  }

  private MockHttpServletRequest ledgerRequest() {
    return new MockHttpServletRequest("GET", "/ledger/balance");
  }
}
