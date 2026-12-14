package io.github.kaikrmen.ledger;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;

@LedgerTest
class TransferEventTest {

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcClient jdbc;

    @Test
    void isWrittenWithTheTransferAndNotForARefusedOne() {
        Api api = new Api(port);
        String from = api.account(100);
        String to = api.account(0);
        long before = events();

        api.transfer(Api.newKey(), from, to, 101);
        assertThat(events()).isEqualTo(before);

        String id = api.transfer(Api.newKey(), from, to, 100).json().get("id").asString();
        assertThat(events()).isEqualTo(before + 1);
        assertThat(jdbc.sql("select payload from outbox_events order by id desc limit 1")
                        .query(String.class)
                        .single())
                .contains(id);

        assertThat(api.get("/internal/outbox/publish", LedgerTest.CRON_SECRET)
                        .json()
                        .get("published")
                        .asInt())
                .isPositive();
        assertThat(api.get("/overview", null).json().get("eventsWaiting").asInt())
                .isZero();
    }

    private long events() {
        return jdbc.sql("select count(*) from outbox_events").query(Long.class).single();
    }
}
