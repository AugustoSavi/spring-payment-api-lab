package com.example.demo;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class LedgerApiTests extends LedgerTestBase {

  @LocalServerPort private int port;

  private final HttpClient client = HttpClient.newHttpClient();
  private final ObjectMapper mapper = new ObjectMapper();

  @Test
  void postInAndOutMovesBalanceAndReplayIsIdempotent() throws Exception {
    String user = "user-" + UUID.randomUUID();
    UUID keyIn = UUID.randomUUID();
    UUID keyOut = UUID.randomUUID();

    JsonNode in1 = post(user, "in", 10_000, keyIn);
    JsonNode out = post(user, "out", 2_500, keyOut);
    // Replay of the same idempotency key returns the original row.
    JsonNode inReplay = post(user, "in", 10_000, keyIn);

    assertThat(in1.get("id").asLong()).isNotEqualTo(out.get("id").asLong());
    assertThat(inReplay.get("id").asLong()).isEqualTo(in1.get("id").asLong());
    assertThat(in1.get("userHash").asText()).hasSize(64);
    assertThat(balance(user)).isEqualTo(7_500L);

    var entries = get("/ledger/entries?userId=" + user);
    assertThat(entries.size()).isEqualTo(2);
  }

  @Test
  void missingOrWrongApiKeyIsRejected() throws Exception {
    var missing = client.send(HttpRequest.newBuilder(
            uri("/ledger/balance?userId=alice")).GET().build(),
        HttpResponse.BodyHandlers.ofString());
    assertThat(missing.statusCode()).isEqualTo(401);
    assertThat(missing.headers().firstValue("WWW-Authenticate")).contains("ApiKey");
    assertThat(missing.body()).contains("invalid_api_key");

    var wrong = client.send(HttpRequest.newBuilder(
            uri("/ledger/balance?userId=alice"))
        .header("X-API-Key", "not-the-test-key")
        .GET().build(), HttpResponse.BodyHandlers.ofString());
    assertThat(wrong.statusCode()).isEqualTo(401);
    assertThat(wrong.body()).contains("invalid_api_key");
  }

  @Test
  void invalidDirectionIsRejected() throws Exception {
    var req = HttpRequest.newBuilder(uri("/ledger/entries"))
        .header("X-API-Key", TEST_API_KEY)
        .header("Content-Type", "application/json")
        .POST(HttpRequest.BodyPublishers.ofString(
            "{\"userId\":\"u1\",\"direction\":\"sideways\",\"amountCents\":100,"
                + "\"idempotencyKey\":\"" + UUID.randomUUID() + "\"}"))
        .build();
    var res = client.send(req, HttpResponse.BodyHandlers.ofString());
    assertThat(res.statusCode()).isEqualTo(400);
  }

  private JsonNode post(String user, String direction, long amountCents, UUID key)
      throws Exception {
    var req = HttpRequest.newBuilder(uri("/ledger/entries"))
        .header("X-API-Key", TEST_API_KEY)
        .header("Content-Type", "application/json")
        .POST(HttpRequest.BodyPublishers.ofString(
            "{\"userId\":\"" + user + "\",\"direction\":\"" + direction
                + "\",\"amountCents\":" + amountCents
                + ",\"idempotencyKey\":\"" + key + "\"}"))
        .build();
    var res = client.send(req, HttpResponse.BodyHandlers.ofString());
    assertThat(res.statusCode()).isEqualTo(200);
    return mapper.readTree(res.body());
  }

  private long balance(String user) throws Exception {
    return get("/ledger/balance?userId=" + user).get("balanceCents").asLong();
  }

  private JsonNode get(String path) throws Exception {
    var req = HttpRequest.newBuilder(uri(path))
        .header("X-API-Key", TEST_API_KEY)
        .GET().build();
    var res = client.send(req, HttpResponse.BodyHandlers.ofString());
    assertThat(res.statusCode()).isEqualTo(200);
    return mapper.readTree(res.body());
  }

  private URI uri(String path) {
    return URI.create("http://127.0.0.1:" + port + path);
  }
}
