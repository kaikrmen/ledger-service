package io.github.kaikrmen.ledger.core;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** A posted transfer never changes. {@code reversesId} is set when it undoes an earlier one. */
public record Transfer(
        UUID id, String description, String currency, UUID reversesId, Instant createdAt, List<Posting> postings) {}
