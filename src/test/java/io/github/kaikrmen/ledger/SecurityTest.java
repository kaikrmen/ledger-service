package io.github.kaikrmen.ledger;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.kaikrmen.ledger.Api.Answer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.web.server.LocalServerPort;

@LedgerTest
class SecurityTest {

    private static final String NEW_ACCOUNT =
            "{\"code\": \"never\", \"name\": \"Never\", \"currency\": \"EUR\", \"overdraftAllowed\": true}";

    @LocalServerPort
    private int port;

    private Api api;

    @BeforeEach
    void connect() {
        api = new Api(port);
    }

    @Test
    void asksForAKey() {
        for (String key : new String[] {null, "wrong", LedgerTest.WRITE_KEY + "x", ""}) {
            Answer answer = api.get("/api/v1/accounts", key);
            assertThat(answer).returns(401, Answer::status).returns("unauthorized", Answer::problem);
            assertThat(answer.raw().headers().firstValue("WWW-Authenticate")).hasValue("Bearer");
            assertThat(answer.raw().headers().firstValue("Content-Type")).hasValue("application/problem+json");
        }
    }

    @Test
    void keepsEachKeyToItsJob() {
        assertThat(api.get("/api/v1/accounts", LedgerTest.READ_KEY).status()).isEqualTo(200);
        assertThat(api.post("/api/v1/accounts", LedgerTest.READ_KEY, null, NEW_ACCOUNT))
                .returns(403, Answer::status)
                .returns("forbidden", Answer::problem);
        assertThat(api.get("/api/v1/accounts", LedgerTest.CRON_SECRET).status()).isEqualTo(403);

        assertThat(api.get("/internal/outbox/publish", null).status()).isEqualTo(401);
        assertThat(api.get("/internal/outbox/publish", LedgerTest.WRITE_KEY).status())
                .isEqualTo(403);
        assertThat(api.get("/internal/outbox/publish", LedgerTest.CRON_SECRET).status())
                .isEqualTo(200);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/", "/assets/ledger.js", "/robots.txt", "/overview", "/openapi.json", "/actuator/health"})
    void leavesThePublicPartOpen(String path) {
        Answer answer = api.get(path, null);
        assertThat(answer.status()).isEqualTo(200);
        assertThat(answer.raw().headers().firstValue("Content-Security-Policy").orElseThrow())
                .contains("default-src 'none'")
                .doesNotContain("unsafe");
    }

    @Test
    void letsLinkPreviewsAskForHeadersOnly() {
        Answer page = api.head("/");
        assertThat(page.status()).isEqualTo(200);
        assertThat(page.raw().headers().firstValue("Cache-Control").orElseThrow())
                .contains("stale-while-revalidate");
        assertThat(api.head("/api/v1/accounts").status()).isEqualTo(401);
    }

    @Test
    void exposesNothingOfTheActuatorExceptHealth() {
        assertThat(api.get("/actuator/health", null).json().propertyNames()).doesNotContain("components", "details");
        for (String path : new String[] {"/actuator", "/actuator/env", "/actuator/beans", "/actuator/heapdump"}) {
            assertThat(api.get(path, null).status()).isEqualTo(401);
            assertThat(api.get(path, LedgerTest.WRITE_KEY).status()).isEqualTo(403);
        }
    }

    @Test
    void namesTheFieldsThatAreWrong() {
        Answer answer = api.post("/api/v1/accounts", LedgerTest.WRITE_KEY, null, """
                {"code": "Not OK", "name": "", "currency": "EURO", "overdraftAllowed": false}""");
        assertThat(answer).returns(400, Answer::status).returns("invalid-request", Answer::problem);
        assertThat(answer.json().get("errors"))
                .extracting(error -> error.get("field").asString())
                .containsExactlyInAnyOrder("code", "name", "currency");

        String unknownField = NEW_ACCOUNT.replace("}", ", \"balanceMinor\": 1000000}");
        assertThat(api.post("/api/v1/accounts", LedgerTest.WRITE_KEY, null, unknownField)
                        .status())
                .isEqualTo(400);
    }
}
