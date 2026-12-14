# 3. One outbox publisher, two drivers

Status: accepted

## Context

Other systems want to know about transfers. Sending a message inside the database transaction is wrong in both orders: send first, and the transfer may still roll back. Commit first, and the process may die before it sends.

The usual answer is a transactional outbox, read by a background thread. But this service also runs on Vercel, where instances stop when no request is active. A background thread would stop with them.

## Decision

- The event is written to `outbox_events` in the same transaction as the transfer.
- `OutboxPublisher` has all the logic. It locks one event with `for update skip locked`, sends it, marks it and commits. It has a limit on events and on time, and stops at the first failure.
- Two small classes start it. `ScheduledDriver` uses a timer every two seconds and is for containers that stay up. `CronDriver` is an HTTP endpoint that only accepts the cron secret, and is for serverless hosts.
- Both can run at the same time, in any number of instances. `skip locked` gives each of them different events.

## Consequences

- Delivery is at least once. If the process dies between sending and marking, the event is sent again with the same id, so receivers must drop ids they know.
- Order is kept while one publisher runs without failures. After a failure, or with several publishers, events can overtake each other.
- After ten failures an event stays in the table for a person to look at.
- A row stays locked while its event is sent. Slow receivers would need a lease column instead.
- The free Vercel plan runs cron jobs once a day. Events can wait that long there. Any other scheduler can call the endpoint more often.
