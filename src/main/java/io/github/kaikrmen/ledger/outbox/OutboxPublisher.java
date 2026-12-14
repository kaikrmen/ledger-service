package io.github.kaikrmen.ledger.outbox;

import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Sends waiting events. It knows nothing about who starts it: a timer inside a container
 * ({@link ScheduledDriver}) or a cron request on a serverless host ({@link CronDriver}).
 */
@Component
public class OutboxPublisher {

    public record Run(int published, boolean stoppedByFailure) {}

    private enum Step {
        PUBLISHED,
        FAILED,
        NOTHING_LEFT
    }

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);

    private final Outbox outbox;
    private final EventSink sink;
    private final TransactionTemplate transaction;

    public OutboxPublisher(Outbox outbox, EventSink sink, TransactionTemplate transaction) {
        this.outbox = outbox;
        this.sink = sink;
        this.transaction = transaction;
    }

    /** Stops at the first failure: if the receiver is down, the next event would fail too. */
    public Run publish(int maxEvents, Duration maxTime) {
        Instant deadline = Instant.now().plus(maxTime);
        int published = 0;
        while (published < maxEvents && Instant.now().isBefore(deadline)) {
            Step step = transaction.execute(status -> publishNext());
            if (step != Step.PUBLISHED) {
                return new Run(published, step == Step.FAILED);
            }
            published++;
        }
        return new Run(published, false);
    }

    /**
     * Sends before marking. If the process dies in between, the event is sent twice: receivers
     * get each event at least once. The other order could lose events.
     */
    private Step publishNext() {
        return outbox.lockNext()
                .map(event -> {
                    try {
                        sink.send(event);
                    } catch (RuntimeException failure) {
                        log.warn("Event {} was not delivered and will be tried again", event.id(), failure);
                        outbox.markFailed(event.id());
                        return Step.FAILED;
                    }
                    outbox.markPublished(event.id());
                    return Step.PUBLISHED;
                })
                .orElse(Step.NOTHING_LEFT);
    }
}
