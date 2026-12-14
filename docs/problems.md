# Problem types

Errors use [RFC 9457](https://www.rfc-editor.org/rfc/rfc9457) problem details. The `type` of an error links to its section here. Branch on the `type`, and show `detail` to people.

## unauthorized

401. No key, or an unknown one. Send `Authorization: Bearer <key>`.

## forbidden

403. The key is valid but is not for this action. The read key cannot write, and only the cron secret can start the outbox run.

## invalid-request

400. One or more fields break a rule. The `errors` list names each field. Other malformed requests, such as broken JSON, a decimal amount or a missing header, also get a 400, with the type `about:blank`.

## not-found

404. There is no account or transfer with this id.

## duplicate-account

409. The account code is taken.

## unbalanced

422. The postings do not add up to zero, or an account appears twice.

## currency-mismatch

422. An account in the transfer holds another currency. Exchange is two transfers, one in each currency.

## insufficient-funds

422. The transfer would take an account below zero. Nothing was written and the idempotency key is still free, so the same request can be sent again later.

## balance-out-of-range

422. The balance would pass 2^53 - 1 minor units. Above that, JSON numbers lose precision in many clients.

## idempotency-key-reused

409. This key was already used for a different request. Use a new key for each new intention.

## already-reversed

409. Someone reversed this transfer with another idempotency key.

## not-reversible

422. This transfer is itself a reversal. Post a new transfer instead.

## internal

500. A fault in the service. The details are in its log, not in the answer.
