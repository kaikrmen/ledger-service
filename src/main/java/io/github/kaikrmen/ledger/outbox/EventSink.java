package io.github.kaikrmen.ledger.outbox;

/** Where events go. An exception means "not delivered", and the event is tried again later. */
@FunctionalInterface
public interface EventSink {

    void send(OutboxEvent event);
}
