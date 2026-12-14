package io.github.kaikrmen.ledger.outbox;

import java.time.Duration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** For hosts where the process keeps running between requests. */
@Component
@EnableScheduling
@ConditionalOnProperty(name = "ledger.outbox-driver", havingValue = "scheduled")
class ScheduledDriver {

    private final OutboxPublisher publisher;

    ScheduledDriver(OutboxPublisher publisher) {
        this.publisher = publisher;
    }

    @Scheduled(fixedDelay = 2_000)
    void publish() {
        publisher.publish(100, Duration.ofSeconds(10));
    }
}
