package io.github.kaikrmen.ledger.core;

/** A request the ledger understands but refuses. The reason decides the HTTP status. */
public class LedgerException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public enum Reason {
        NOT_FOUND,
        DUPLICATE_ACCOUNT,
        UNBALANCED,
        CURRENCY_MISMATCH,
        INSUFFICIENT_FUNDS,
        BALANCE_OUT_OF_RANGE,
        IDEMPOTENCY_KEY_REUSED,
        ALREADY_REVERSED,
        NOT_REVERSIBLE
    }

    private final Reason reason;

    public LedgerException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
