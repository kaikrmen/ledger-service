package io.github.kaikrmen.ledger.core;

import java.time.Instant;
import java.util.UUID;

/** {@code overdraftAllowed} marks accounts that stand for the outside world, such as a bank. */
public record Account(
        UUID id,
        String code,
        String name,
        String currency,
        boolean overdraftAllowed,
        long balanceMinor,
        Instant createdAt) {}
