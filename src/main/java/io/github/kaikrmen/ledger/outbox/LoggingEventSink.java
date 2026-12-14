package io.github.kaikrmen.ledger.outbox;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Stands in for a message broker. Writes the id and type, never the amounts. */
@Component
class LoggingEventSink implements EventSink {

    private static final Logger log = LoggerFactory.getLogger(LoggingEventSink.class);

    @Override
    public void send(OutboxEvent event) {
        log.info("Published event {} ({})", event.id(), event.type());
    }
}
