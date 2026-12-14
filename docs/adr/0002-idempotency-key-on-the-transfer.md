# 2. The idempotency key lives on the transfer

Status: accepted

## Context

A client that gets no answer does not know if the transfer happened. It has to be able to send the request again without paying twice, also when both copies arrive at the same time.

## Decision

- Posting and reversing need an `Idempotency-Key`. It is a unique column of `transfers`, next to a SHA-256 hash of the request.
- The first step of a transfer is `insert ... on conflict do nothing`. If another request with the same key is still running, the database makes the second one wait for it.
- If no row was inserted, the stored hash decides. The same hash returns the original transfer, and a different one is a 409. The header `Idempotent-Replayed` tells the two successes apart.
- A refused transfer rolls back, and its key with it. A payment that failed for lack of funds can be retried with the same key.

## Alternatives

- **A separate table of keys and saved responses** also works for endpoints that write nothing, and allows keys to expire. Here every use of a key creates exactly one transfer, and transfers never change, so the transfer is the saved response.

## Consequences

- There is no state between "key stored" and "transfer done" that would need cleaning up.
- Keys are kept as long as the transfer, which is for ever.
- Keys belong to the whole service. With more than one client, the unique column would become client and key.
