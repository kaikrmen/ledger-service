package io.github.kaikrmen.ledger;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.kaikrmen.ledger.Api.Answer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;

@LedgerTest
class ConcurrencyTest {

    @LocalServerPort
    private int port;

    private Api api;

    @BeforeEach
    void connect() {
        api = new Api(port);
    }

    @Test
    void neverSpendsTheSameMoneyTwice() throws Exception {
        String account = api.account(1_000);
        String other = api.account(0);

        List<Answer> answers =
                Parallel.run(Collections.nCopies(40, () -> api.transfer(Api.newKey(), account, other, 100)));

        assertThat(answers).filteredOn(answer -> answer.status() == 201).hasSize(10);
        assertThat(answers)
                .filteredOn(answer -> answer.status() != 201)
                .hasSize(30)
                .extracting(Answer::problem)
                .containsOnly("insufficient-funds");
        assertThat(api.balance(account)).isZero();
        assertThat(api.balance(other)).isEqualTo(1_000);
    }

    @Test
    void doesNotDeadlockWhenTransfersCross() throws Exception {
        String left = api.account(10_000);
        String right = api.account(10_000);
        List<Callable<Answer>> crossing = new ArrayList<>();
        for (int i = 0; i < 15; i++) {
            crossing.add(() -> api.transfer(Api.newKey(), left, right, 7));
            crossing.add(() -> api.transfer(Api.newKey(), right, left, 3));
        }

        assertThat(Parallel.run(crossing)).extracting(Answer::status).containsOnly(201);
        assertThat(api.balance(left)).isEqualTo(10_000 - 15 * 4);
        assertThat(api.balance(right)).isEqualTo(10_000 + 15 * 4);
    }

    @Test
    void reversesOnceWhenTwoPeopleClickTogether() throws Exception {
        String from = api.account(100);
        String to = api.account(0);
        String id = api.transfer(Api.newKey(), from, to, 100).json().get("id").asString();

        List<Answer> answers = Parallel.run(Collections.nCopies(6, () -> api.reverse(id, Api.newKey())));

        assertThat(answers).extracting(Answer::status).containsOnlyOnce(201).contains(409);
        assertThat(api.balance(from)).isEqualTo(100);
    }
}
