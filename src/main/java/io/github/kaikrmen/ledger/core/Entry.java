package io.github.kaikrmen.ledger.core;

import java.time.Instant;
import java.util.UUID;

/** A posting as seen from its account, for statements. */
public record Entry(long id, UUID transferId, String description, long amountMinor, Instant createdAt) {}
