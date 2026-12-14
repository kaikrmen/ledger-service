package io.github.kaikrmen.ledger;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

/** Grants and triggers that only exist on PostgreSQL. Tries to get around the Java code. */
@LedgerTest
@EnabledIfEnvironmentVariable(named = "LEDGER_TEST_DATABASE_URL", matches = ".+")
class PostgresHistoryTest {

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private TransactionTemplate transaction;

    @ParameterizedTest
    @ValueSource(
            strings = {
                "update postings set amount_minor = 1",
                "delete from postings",
                "update transfers set description = 'changed'",
                "truncate transfers cascade",
                "alter table postings disable trigger all",
                "update accounts set overdraft_allowed = true"
            })
    void cannotBeRewrittenByTheService(String sql) {
        assertThatThrownBy(() -> jdbc.sql(sql).update()).hasStackTraceContaining("ERROR:");
    }

    @Test
    void refusesATransferThatDoesNotBalanceAtCommit() {
        Api api = new Api(port);
        UUID account = UUID.fromString(api.account(0));
        UUID transfer = UUID.randomUUID();

        assertThatThrownBy(() -> transaction.executeWithoutResult(status -> {
                    jdbc.sql("""
                            insert into transfers (id, idempotency_key, request_hash, description, currency)
                            values (?, ?, 'x', 'Money from nowhere', 'EUR')""").params(transfer, transfer.toString()).update();
                    jdbc.sql("insert into postings (transfer_id, account_id, amount_minor) values (?, ?, 100)")
                            .params(transfer, account)
                            .update();
                }))
                .hasStackTraceContaining("does not add up to zero");
    }
}
