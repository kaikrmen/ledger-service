package io.github.kaikrmen.ledger;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.kaikrmen.ledger.Api.Answer;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;

@LedgerTest
class IdempotencyTest {

    @LocalServerPort
    private int port;

    private Api api;

    @BeforeEach
    void connect() {
        api = new Api(port);
    }

    @Test
    void returnsTheFirstResultForTheSameKeyAndBody() {
        String from = api.account(1_000);
        String to = api.account(0);
        String key = Api.newKey();

        Answer first = api.transfer(key, from, to, 100);
        Answer second = api.transfer(key, from, to, 100);

        assertThat(second.status()).isEqualTo(first.status());
        assertThat(second.raw().body()).isEqualTo(first.raw().body());
        assertThat(first.raw().headers().firstValue("Idempotent-Replayed")).hasValue("false");
        assertThat(second.raw().headers().firstValue("Idempotent-Replayed")).hasValue("true");
        assertThat(api.balance(to)).isEqualTo(100);
    }

    @Test
    void refusesTheSameKeyWithAnotherBody() {
        String from = api.account(1_000);
        String to = api.account(0);
        String key = Api.newKey();
        String transferId = api.transfer(key, from, to, 100).json().get("id").asString();

        assertThat(api.transfer(key, from, to, 101))
                .returns(409, Answer::status)
                .returns("idempotency-key-reused", Answer::problem);
        assertThat(api.reverse(transferId, key))
                .returns(409, Answer::status)
                .returns("idempotency-key-reused", Answer::problem);
        assertThat(api.balance(to)).isEqualTo(100);
    }

    @Test
    void postsOnceWhenTheSameRequestArrivesManyTimesTogether() throws Exception {
        String from = api.account(1_000);
        String to = api.account(0);
        String key = Api.newKey();

        List<Answer> answers = Parallel.run(Collections.nCopies(12, () -> api.transfer(key, from, to, 100)));

        assertThat(answers).extracting(Answer::status).containsOnly(201);
        assertThat(answers)
                .extracting(answer -> answer.raw().body())
                .hasSameSizeAs(answers)
                .containsOnly(answers.getFirst().raw().body());
        assertThat(api.balance(to)).isEqualTo(100);
    }

    @Test
    void needsAWellFormedKey() {
        String body = Api.transferBody(api.account(10), api.account(0), 1);
        for (String key : new String[] {null, "not a key", "x".repeat(81)}) {
            assertThat(api.post("/api/v1/transfers", LedgerTest.WRITE_KEY, key, body)
                            .status())
                    .isEqualTo(400);
        }
    }
}
