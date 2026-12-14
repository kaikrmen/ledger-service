package io.github.kaikrmen.ledger.outbox;

/** {@code id} is stable across retries, so a receiver can use it to drop duplicates. */
public record OutboxEvent(long id, String type, String payload) {}
