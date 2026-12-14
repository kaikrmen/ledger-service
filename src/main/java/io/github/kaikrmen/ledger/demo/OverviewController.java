package io.github.kaikrmen.ledger.demo;

import io.github.kaikrmen.ledger.core.Account;
import io.github.kaikrmen.ledger.core.LedgerRepository;
import io.github.kaikrmen.ledger.core.Transfer;
import io.github.kaikrmen.ledger.outbox.Outbox;
import io.swagger.v3.oas.annotations.Hidden;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Feeds the public page. Off by default, because a real ledger does not publish its balances. */
@Hidden
@RestController
@ConditionalOnProperty(name = "ledger.public-overview", havingValue = "true")
class OverviewController {

    record CurrencyCheck(String currency, long postings, long sumMinor) {}

    record Overview(
            Instant asOf,
            List<Account> accounts,
            List<Transfer> transfers,
            List<CurrencyCheck> checks,
            long accountsOutOfStep,
            long eventsWaiting) {}

    private final LedgerRepository ledger;
    private final Outbox outbox;
    private final JdbcClient jdbc;

    OverviewController(LedgerRepository ledger, Outbox outbox, JdbcClient jdbc) {
        this.ledger = ledger;
        this.outbox = outbox;
        this.jdbc = jdbc;
    }

    /** The answer may be shared for 30 seconds, so a busy page does not mean a busy database. */
    @GetMapping("/overview")
    @Transactional(readOnly = true)
    ResponseEntity<Overview> overview() {
        Overview overview = new Overview(
                Instant.now(),
                ledger.listAccounts(50),
                ledger.recentTransfers(12),
                checkCurrencies(),
                countAccountsOutOfStep(),
                outbox.countPending());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ZERO)
                        .sMaxAge(Duration.ofSeconds(30))
                        .cachePublic())
                .body(overview);
    }

    private List<CurrencyCheck> checkCurrencies() {
        String sql = """
                select a.currency, count(*) as postings, cast(sum(p.amount_minor) as bigint) as sum_minor
                from postings p join accounts a on a.id = p.account_id
                group by a.currency order by a.currency""";
        return jdbc.sql(sql)
                .query((row, number) ->
                        new CurrencyCheck(row.getString("currency"), row.getLong("postings"), row.getLong("sum_minor")))
                .list();
    }

    /** Balances are stored for speed. This recounts them from the postings, which are the truth. */
    private long countAccountsOutOfStep() {
        String sql = """
                select count(*) from accounts a
                where a.balance_minor <> (
                  select coalesce(sum(p.amount_minor), 0) from postings p where p.account_id = a.id)""";
        return jdbc.sql(sql).query(Long.class).single();
    }
}
