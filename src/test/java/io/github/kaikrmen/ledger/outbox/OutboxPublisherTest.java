package io.github.kaikrmen.ledger.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.kaikrmen.ledger.outbox.OutboxPublisher.Run;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

class OutboxPublisherTest {

    private static final Duration PLENTY = Duration.ofSeconds(30);

    private final DriverManagerDataSource database = new DriverManagerDataSource(
            "jdbc:h2:mem:outbox;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1");
    private final JdbcClient jdbc = JdbcClient.create(database);
    private final TransactionTemplate transaction = new TransactionTemplate(new JdbcTransactionManager(database));
    private final Outbox outbox = new Outbox(jdbc, new JsonMapper());
    private final List<Long> delivered = new ArrayList<>();

    @BeforeEach
    void fill() {
        jdbc.sql("""
                create table outbox_events (
                  id bigint generated always as identity primary key, type varchar(60), payload text,
                  attempts integer default 0, published_at timestamp with time zone)""").update();
        for (int i = 0; i < 5; i++) {
            outbox.add("test", List.of(i));
        }
    }

    @AfterEach
    void drop() {
        jdbc.sql("drop all objects").update();
    }

    private OutboxPublisher publisher(EventSink sink) {
        return new OutboxPublisher(outbox, sink, transaction);
    }

    @Test
    void publishesInOrderAndOnlyOnce() {
        OutboxPublisher publisher = publisher(event -> delivered.add(event.id()));
        assertThat(publisher.publish(100, PLENTY)).isEqualTo(new Run(5, false));
        assertThat(publisher.publish(100, PLENTY)).isEqualTo(new Run(0, false));
        assertThat(delivered).containsExactly(1L, 2L, 3L, 4L, 5L);
    }

    @Test
    void staysWithinItsLimits() {
        OutboxPublisher publisher = publisher(event -> delivered.add(event.id()));
        assertThat(publisher.publish(2, PLENTY)).isEqualTo(new Run(2, false));
        assertThat(publisher.publish(100, Duration.ZERO)).isEqualTo(new Run(0, false));
        assertThat(outbox.countPending()).isEqualTo(3);
    }

    @Test
    void keepsAnEventThatWasNotDeliveredAndLetsOthersPassIt() {
        EventSink refusesTheFirst = event -> {
            if (event.id() == 1) {
                throw new IllegalStateException("receiver said no");
            }
            delivered.add(event.id());
        };
        assertThat(publisher(refusesTheFirst).publish(100, PLENTY)).isEqualTo(new Run(0, true));
        assertThat(publisher(refusesTheFirst).publish(100, PLENTY)).isEqualTo(new Run(4, true));

        assertThat(publisher(event -> delivered.add(event.id())).publish(100, PLENTY))
                .isEqualTo(new Run(1, false));
        assertThat(delivered).containsExactly(2L, 3L, 4L, 5L, 1L);
    }

    @Test
    void givesUpOnAnEventAfterTenAttempts() {
        OutboxPublisher failing = publisher(event -> {
            throw new IllegalStateException("down");
        });
        for (int i = 0; i < 5 * Outbox.MAX_ATTEMPTS; i++) {
            assertThat(failing.publish(1, PLENTY).stoppedByFailure()).isTrue();
        }
        assertThat(failing.publish(1, PLENTY)).isEqualTo(new Run(0, false));
        assertThat(outbox.countPending()).isEqualTo(5);
    }
}
