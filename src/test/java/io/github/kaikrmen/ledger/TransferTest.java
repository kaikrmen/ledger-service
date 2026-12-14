package io.github.kaikrmen.ledger;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.kaikrmen.ledger.Api.Answer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.web.server.LocalServerPort;
import tools.jackson.databind.JsonNode;

@LedgerTest
class TransferTest {

    @LocalServerPort
    private int port;

    private Api api;

    @BeforeEach
    void connect() {
        api = new Api(port);
    }

    @Test
    void movesMoneyAndKeepsTheSumAtZero() {
        String buyer = api.account(10_000);
        String seller = api.account(0);
        String fees = api.account(0);

        Answer answer =
                api.post("/api/v1/transfers", LedgerTest.WRITE_KEY, Api.newKey(), """
                {"description": "Sale with a fee", "currency": "EUR", "postings": [
                  {"accountId": "%s", "amountMinor": -2500},
                  {"accountId": "%s", "amountMinor": 2250},
                  {"accountId": "%s", "amountMinor": 250}]}""".formatted(buyer, seller, fees));

        assertThat(answer.status()).isEqualTo(201);
        assertThat(answer.raw().headers().firstValue("Location"))
                .hasValue("/api/v1/transfers/" + answer.json().get("id").asString());
        assertThat(api.balance(buyer)).isEqualTo(7_500);
        assertThat(api.balance(seller)).isEqualTo(2_250);
        assertThat(api.balance(fees)).isEqualTo(250);

        JsonNode overview = api.get("/overview", null).json();
        assertThat(overview.get("checks"))
                .allSatisfy(check -> assertThat(check.get("sumMinor").asLong()).isZero());
        assertThat(overview.get("accountsOutOfStep").asLong()).isZero();
    }

    @Test
    void refusesAnOverdraftAndWritesNothing() {
        String poor = api.account(100);
        String rich = api.account(0);
        String key = Api.newKey();

        assertThat(api.transfer(key, poor, rich, 101))
                .returns(422, Answer::status)
                .returns("insufficient-funds", Answer::problem);
        assertThat(api.balance(poor)).isEqualTo(100);
        assertThat(api.balance(rich)).isZero();

        // The key was not used up by the failure, so the same request can succeed later.
        api.transfer(Api.newKey(), api.open(true), poor, 1);
        assertThat(api.transfer(key, poor, rich, 101).status()).isEqualTo(201);
    }

    @Test
    void refusesPostingsThatDoNotBalance() {
        String from = api.account(500);
        String to = api.account(0);
        String oneSided = Api.transferBody(from, to, 100).replace("-100", "-99");
        String sameAccountTwice = Api.transferBody(from, from, 100);

        for (String body : new String[] {oneSided, sameAccountTwice}) {
            assertThat(api.post("/api/v1/transfers", LedgerTest.WRITE_KEY, Api.newKey(), body))
                    .returns(422, Answer::status)
                    .returns("unbalanced", Answer::problem);
        }
        assertThat(api.balance(from)).isEqualTo(500);
    }

    @Test
    void refusesAnotherCurrencyAndUnknownAccounts() {
        String from = api.account(500);
        String dollars = Api.transferBody(from, api.account(0), 100).replace("EUR", "USD");
        assertThat(api.post("/api/v1/transfers", LedgerTest.WRITE_KEY, Api.newKey(), dollars))
                .returns(422, Answer::status)
                .returns("currency-mismatch", Answer::problem);

        assertThat(api.transfer(Api.newKey(), from, "00000000-0000-4000-8000-000000000000", 1))
                .returns(404, Answer::status)
                .returns("not-found", Answer::problem);
        assertThat(api.balance(from)).isEqualTo(500);
    }

    @ParameterizedTest
    @ValueSource(strings = {"10.5", "1e2", "\"100\"", "null", "0.0", "1000000000000001", "99999999999999999999"})
    void acceptsOnlyWholeNumbersAsAmounts(String amount) {
        String body = Api.transferBody(api.open(true), api.open(false), 100).replace(": 100}", ": " + amount + "}");
        Answer answer = api.post("/api/v1/transfers", LedgerTest.WRITE_KEY, Api.newKey(), body);
        assertThat(answer.status()).isEqualTo(400);
        assertThat(answer.raw().headers().firstValue("Content-Type")).hasValue("application/problem+json");
    }

    @Test
    void refusesABalanceThatJsonClientsCannotHoldExactly() {
        String outside = api.open(true);
        String account = api.open(false);
        long step = 1_000_000_000_000_000L;
        for (int i = 0; i < 9; i++) {
            assertThat(api.transfer(Api.newKey(), outside, account, step).status())
                    .isEqualTo(201);
        }
        assertThat(api.transfer(Api.newKey(), outside, account, step))
                .returns(422, Answer::status)
                .returns("balance-out-of-range", Answer::problem);
    }

    @Test
    void pagesThroughAStatementNewestFirst() {
        String account = api.account(300);
        String other = api.account(0);
        api.transfer(Api.newKey(), account, other, 10);
        api.transfer(Api.newKey(), account, other, 20);

        JsonNode first = api.get("/api/v1/accounts/" + account + "/entries?limit=2", LedgerTest.READ_KEY)
                .json();
        assertThat(first.get("entries"))
                .extracting(entry -> entry.get("amountMinor").asLong())
                .containsExactly(-20L, -10L);
        String next = "/api/v1/accounts/" + account + "/entries?limit=2&before="
                + first.get("nextBefore").asLong();
        JsonNode last = api.get(next, LedgerTest.READ_KEY).json();
        assertThat(last.get("entries"))
                .extracting(entry -> entry.get("amountMinor").asLong())
                .containsExactly(300L);
        assertThat(last.get("nextBefore").isNull()).isTrue();
    }

    @Test
    void reversesOnceAndLeavesTheOriginalAlone() {
        String from = api.account(500);
        String to = api.account(0);
        Answer original = api.transfer(Api.newKey(), from, to, 200);
        String id = original.json().get("id").asString();

        Answer reversal = api.reverse(id, Api.newKey());
        assertThat(reversal.status()).isEqualTo(201);
        assertThat(reversal.json().get("reversesId").asString()).isEqualTo(id);
        assertThat(api.balance(from)).isEqualTo(500);
        assertThat(api.balance(to)).isZero();
        assertThat(api.get("/api/v1/transfers/" + id, LedgerTest.READ_KEY).json())
                .isEqualTo(original.json());

        assertThat(api.reverse(id, Api.newKey()))
                .returns(409, Answer::status)
                .returns("already-reversed", Answer::problem);
        assertThat(api.reverse(reversal.json().get("id").asString(), Api.newKey()))
                .returns(422, Answer::status)
                .returns("not-reversible", Answer::problem);
    }
}
