package io.github.kaikrmen.ledger.outbox;

import io.swagger.v3.oas.annotations.Hidden;
import java.time.Duration;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * For serverless hosts, where threads stop between requests. Only the cron secret opens it.
 * It is a GET because that is what Vercel Cron sends.
 */
@Hidden
@RestController
class CronDriver {

    private final OutboxPublisher publisher;

    CronDriver(OutboxPublisher publisher) {
        this.publisher = publisher;
    }

    @GetMapping("/internal/outbox/publish")
    OutboxPublisher.Run publish() {
        return publisher.publish(500, Duration.ofSeconds(20));
    }
}
