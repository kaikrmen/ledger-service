package io.github.kaikrmen.ledger;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.util.UUID;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Talks to the running service over HTTP, the way a client would. */
class Api {

    record Answer(int status, HttpResponse<String> raw) {

        JsonNode json() {
            return JSON.readTree(raw.body());
        }

        /** The last part of the problem type, for example "insufficient-funds". */
        String problem() {
            String type = json().path("type").asString("");
            return type.substring(type.indexOf('#') + 1);
        }
    }

    private static final JsonMapper JSON = new JsonMapper();

    private final HttpClient http = HttpClient.newHttpClient();
    private final String base;

    Api(int port) {
        this.base = "http://127.0.0.1:" + port;
    }

    Answer get(String path, String key) {
        return send(request(path, key).GET());
    }

    Answer head(String path) {
        return send(request(path, null).HEAD());
    }

    Answer post(String path, String key, String idempotencyKey, String body) {
        HttpRequest.Builder request = request(path, key)
                .header("Content-Type", "application/json")
                .POST(body == null ? BodyPublishers.noBody() : BodyPublishers.ofString(body));
        if (idempotencyKey != null) {
            request.header("Idempotency-Key", idempotencyKey);
        }
        return send(request);
    }

    /** Opens an account with a unique code and, if asked, pays money in from an outside account. */
    String account(long openingBalance) {
        String account = open(false);
        if (openingBalance > 0) {
            transfer(newKey(), open(true), account, openingBalance);
        }
        return account;
    }

    String open(boolean overdraftAllowed) {
        String body = """
                {"code": "t-%s", "name": "Test", "currency": "EUR", "overdraftAllowed": %s}""".formatted(UUID.randomUUID(), overdraftAllowed);
        return post("/api/v1/accounts", LedgerTest.WRITE_KEY, null, body)
                .json()
                .get("id")
                .asString();
    }

    Answer transfer(String idempotencyKey, String from, String to, long amount) {
        return post("/api/v1/transfers", LedgerTest.WRITE_KEY, idempotencyKey, transferBody(from, to, amount));
    }

    static String transferBody(String from, String to, long amount) {
        return """
                {"description": "Test", "currency": "EUR", "postings": [
                  {"accountId": "%s", "amountMinor": %d}, {"accountId": "%s", "amountMinor": %d}]}""".formatted(from, -amount, to, amount);
    }

    Answer reverse(String transferId, String idempotencyKey) {
        return post("/api/v1/transfers/" + transferId + "/reversal", LedgerTest.WRITE_KEY, idempotencyKey, null);
    }

    long balance(String account) {
        return get("/api/v1/accounts/" + account, LedgerTest.READ_KEY)
                .json()
                .get("balanceMinor")
                .asLong();
    }

    static String newKey() {
        return UUID.randomUUID().toString();
    }

    private HttpRequest.Builder request(String path, String key) {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(base + path));
        return key == null ? request : request.header("Authorization", "Bearer " + key);
    }

    private Answer send(HttpRequest.Builder request) {
        try {
            HttpResponse<String> response = http.send(request.build(), BodyHandlers.ofString());
            return new Answer(response.statusCode(), response);
        } catch (IOException | InterruptedException failure) {
            throw new IllegalStateException(failure);
        }
    }
}
