# 1. Locked balances over append-only postings

Status: accepted

## Context

Two requests that spend the same money at the same moment must not both succeed. And the history has to show what happened, including the mistakes.

A balance can be calculated from all postings each time. That is always right, but it gets slower with every entry, and checking it safely still needs a lock.

## Decision

- Postings are the truth. They are added and never changed. A mistake is corrected by a second transfer with the opposite signs, which points at the first.
- Each account also stores its balance. It changes in the same transaction as the postings, so the two commit together or not at all.
- A transfer locks its accounts with `select ... for update`, ordered by id, and then checks the balance. A second transfer over the same account waits and then sees the new balance. The fixed order prevents two transfers from waiting for each other.
- The database repeats the important rules, in case the Java code is wrong. A check constraint refuses a negative balance. On PostgreSQL, a trigger at commit refuses a transfer that does not add up to zero, and grants and triggers refuse changes to the history.
- The public page recalculates every balance from the postings and reports any difference.

## Alternatives

- **Serializable isolation** needs no explicit locks, but makes every client path handle retries.
- **Optimistic versions on accounts** fail often on busy accounts, such as the one that collects fees.

## Consequences

- Transfers over one busy account run one after the other. For a single very busy account, the usual answer is to split it into several and add them up.
- A lock is held during a few short statements and never during a network call. That is one reason for the outbox.
