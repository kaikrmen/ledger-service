package io.github.kaikrmen.ledger.core;

import java.util.UUID;

/** One line of a transfer. A positive amount raises the balance of the account. */
public record Posting(UUID accountId, long amountMinor) {

    Posting reversed() {
        return new Posting(accountId, -amountMinor);
    }
}
