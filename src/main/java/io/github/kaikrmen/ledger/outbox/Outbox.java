package io.github.kaikrmen.ledger.outbox;

import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

/** Events wait in the same database as the ledger, so a transfer and its event commit together. */
@Repository
public class Outbox {

    /** After this many failures an event is left for a person to look at. */
    static final int MAX_ATTEMPTS = 10;

    private final JdbcClient jdbc;
    private final JsonMapper json;

    public Outbox(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    public void add(String type, Object payload) {
        jdbc.sql("insert into outbox_events (type, payload) values (?, ?)")
                .params(type, json.writeValueAsString(payload))
                .update();
    }

    /** Locks one waiting event. Rows that another publisher holds are skipped, not waited for. */
    Optional<OutboxEvent> lockNext() {
        String sql = """
                select id, type, payload from outbox_events
                where published_at is null and attempts < ?
                order by attempts, id limit 1 for update skip locked""";
        return jdbc.sql(sql)
                .param(MAX_ATTEMPTS)
                .query((row, number) ->
                        new OutboxEvent(row.getLong("id"), row.getString("type"), row.getString("payload")))
                .optional();
    }

    void markPublished(long id) {
        jdbc.sql("update outbox_events set published_at = current_timestamp, attempts = attempts + 1 where id = ?")
                .param(id)
                .update();
    }

    void markFailed(long id) {
        jdbc.sql("update outbox_events set attempts = attempts + 1 where id = ?")
                .param(id)
                .update();
    }

    public long countPending() {
        return jdbc.sql("select count(*) from outbox_events where published_at is null")
                .query(Long.class)
                .single();
    }
}
