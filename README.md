# ledger-service

A double-entry ledger API. It moves money between accounts, never loses a cent, and can prove it.

**Live demo:** https://ledger-service-kl.vercel.app

This is a personal portfolio project by Carmen Cecilia Leon. It is small on purpose, so that every part can be read in one sitting.

![The public page: proof, accounts and transfers](docs/page.png)

## The problem

Storing a balance as a number and changing it is easy to get wrong. A retry pays twice. Two requests spend the same money. A correction overwrites what happened.

This service follows the rule that bookkeepers have used for centuries: money only moves. Every transfer is a set of postings that add up to zero, and nothing is ever edited. On top of that:

- The same request sent twice is carried out once.
- An account cannot go below zero, however many requests arrive together.
- A mistake is corrected by a reversal, and both stay visible.
- Other systems hear about each transfer, even if the service stops at the worst moment.

## Try it

You need Java 21. The Maven wrapper does the rest.

```bash
git clone https://github.com/kaikrmen/ledger-service.git
cd ledger-service
./mvnw spring-boot:run
```

Open http://localhost:8080. This mode uses an in-memory H2 database with sample data, and prints new random keys to the console at every start. The API documentation is at `/docs`.

## The API

Amounts are whole minor units: `1250` is 12.50 euros or 1250 yen. Decimals and text are refused, not rounded. A positive amount raises the balance of an account and a negative one lowers it.

| Method and path | Key |
| --- | --- |
| `POST /api/v1/accounts` | write |
| `GET /api/v1/accounts?limit=` | read or write |
| `GET /api/v1/accounts/{id}` | read or write |
| `GET /api/v1/accounts/{id}/entries?before=&limit=` | read or write |
| `POST /api/v1/transfers` | write |
| `GET /api/v1/transfers/{id}` | read or write |
| `POST /api/v1/transfers/{id}/reversal` | write |
| `GET /internal/outbox/publish` | cron |

```bash
export BASE=http://localhost:8080
export KEY=...        # the write key from the console

# Two accounts. The bank stands for the outside world, so it may go below zero.
BANK=$(curl -s $BASE/api/v1/accounts -H "Authorization: Bearer $KEY" -H 'Content-Type: application/json' \
  -d '{"code":"usd.bank","name":"Bank","currency":"USD","overdraftAllowed":true}' | jq -r .id)
ANA=$(curl -s $BASE/api/v1/accounts -H "Authorization: Bearer $KEY" -H 'Content-Type: application/json' \
  -d '{"code":"usd.ana","name":"Ana","currency":"USD","overdraftAllowed":false}' | jq -r .id)

# Pay in 50 dollars. Run it twice: the second answer is the same and nothing more is paid.
curl -i $BASE/api/v1/transfers -H "Authorization: Bearer $KEY" -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: deposit-1' \
  -d "{\"description\":\"Deposit\",\"currency\":\"USD\",\"postings\":[
       {\"accountId\":\"$BANK\",\"amountMinor\":-5000},{\"accountId\":\"$ANA\",\"amountMinor\":5000}]}"

# Try to take out more than there is: 422 insufficient-funds.
curl -s $BASE/api/v1/transfers -H "Authorization: Bearer $KEY" -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: withdrawal-1' \
  -d "{\"description\":\"Withdrawal\",\"currency\":\"USD\",\"postings\":[
       {\"accountId\":\"$ANA\",\"amountMinor\":-5001},{\"accountId\":\"$BANK\",\"amountMinor\":5001}]}"
```

Errors are RFC 9457 problem details. Each `type` links to its entry in [docs/problems.md](docs/problems.md).

## Architecture

```mermaid
flowchart LR
  client["Client"] -->|"API key"| filter["Key check"] --> api["REST controllers"]
  visitor["Visitor"] --> page["Public page<br/>read only"]
  api --> ledger["Ledger<br/>one transaction per call"]
  subgraph db["One database transaction"]
    transfers["transfers"]
    postings["postings"]
    balances["account balances"]
    outbox["outbox_events"]
  end
  ledger --> transfers & postings & balances & outbox
  page --> db
  timer["Timer<br/>in containers"] --> publisher["OutboxPublisher"]
  cron["Cron request<br/>on serverless hosts"] --> publisher
  publisher --> outbox
  publisher --> sink["EventSink"]
```

| Package | What is there |
| --- | --- |
| `core` | `Ledger` has the rules and `LedgerRepository` has the SQL. Start here. |
| `outbox` | Events, the publisher and its two drivers |
| `api` | Controllers, input rules and error answers |
| `security` | Keys and who may call what |
| `database` | Connection, startup check and the migration step |
| `demo` | Sample data and the public page |

### How events leave the service

The event is saved in the same transaction as the transfer, so there is never one without the other. A publisher sends waiting events afterwards.

There is one publisher and two ways to start it. In a container that stays up, a timer starts it every two seconds. On a serverless host, threads stop between requests, so a cron job calls `/internal/outbox/publish` with a secret. Each run is limited to 500 events and 20 seconds. Choose with `LEDGER_OUTBOX_DRIVER`: `scheduled` or `cron`.

Delivery is at least once, so receivers should ignore an event id they have already seen. In this project the receiver is the log. A real one would implement `EventSink`, a single method.

## Design decisions

- [Locked balances over append-only postings](docs/adr/0001-locked-balances-and-append-only-postings.md)
- [The idempotency key lives on the transfer](docs/adr/0002-idempotency-key-on-the-transfer.md)
- [One outbox publisher, two drivers](docs/adr/0003-one-outbox-publisher-two-drivers.md)
- [Fast start with class data sharing](docs/adr/0004-fast-start-with-class-data-sharing.md), with measurements

Smaller choices:

| Choice | Reason | Price |
| --- | --- | --- |
| `JdbcClient` and SQL, no JPA | Lock order and `on conflict` are the point of the project and should be visible. It also starts faster. | Rows are mapped by hand. |
| `long` minor units | Exact and fast. The limit of 2^53 - 1 keeps JSON clients exact too. | Not suited to units smaller than a cent or to very large sums. |
| A list of postings, not "from" and "to" | One transfer can split a sale between the seller and the fee. | Clients must send amounts that add up. |

## Security

| Risk | What stops it |
| --- | --- |
| Guessing a key | Keys have at least 32 characters. Digests are compared in constant time, and all keys are always checked. |
| A key that can do too much | Three keys: write, read and cron. Each opens only its own paths. Any other path is closed by default. |
| Starting without protection | The service stops if a key or the database address is missing or too short, and there is no default profile that works without them |
| Changing the past | The service connects as `ledger_app`, which cannot update or delete postings. It checks this before the port opens. On PostgreSQL, triggers refuse the owner too. |
| Exposed internals | The actuator offers `health` without details and nothing else. Errors never contain stack traces. |
| Publishing balances by accident | The public page is off unless `LEDGER_PUBLIC_OVERVIEW` is `true` |
| Script injection on the page | A strict content security policy, and text is added as text, never as HTML |

There is no rate limit in the service, because a counter in one instance would say little about the others. The public page has a shared cache time of 30 seconds. For a real limit, add a rule in the firewall of the host.

## Tests

```bash
./mvnw verify                          # compile with warnings as errors, and test
./mvnw spotless:check                  # formatting
./scripts/check-vulnerabilities.sh     # every dependency version against osv.dev (needs curl and jq)
```

The tests start the real service and call it over HTTP. Some highlights:

- 40 withdrawals at the same moment from an account with money for 10: exactly 10 succeed.
- 30 transfers that cross between two accounts: no deadlock.
- The same request 12 times at once: one transfer, twelve identical answers.
- Decimals, text, exponents and amounts that are too large: refused.
- A failing event receiver: nothing is lost and other events can pass.
- Every missing secret: the service does not start.

### Which database the tests ran against

Both. The default run uses **H2 2.5 in PostgreSQL mode**, and seven checks that need PostgreSQL are skipped there. The full suite also passed on **PostgreSQL 18**, connected as the restricted role. CI repeats both. To run it yourself against a migrated database:

```bash
LEDGER_TEST_DATABASE_URL='postgresql://ledger_app:...@localhost:5432/ledger' ./mvnw test
```

What differs between the two:

| | H2 (demo) | PostgreSQL |
| --- | --- | --- |
| Transfer must add up to zero | Java code only | Java code and a trigger at commit |
| History cannot change | No code does it, but the database would allow it | Grants and triggers refuse it |
| Restricted role | No, one user | Yes, checked at startup |
| Waiting for a lock | Gives up after 10 seconds | Waits until the host or client gives up |

## Deploying to Vercel

Vercel builds the `Dockerfile` and runs the image as a function. This feature, Container Runtime, is in beta and was open to all plans, including the free one, in December 2026. A free instance has 2 GB of memory and one CPU. The service itself is limited to fit into 512 MB.

You need a PostgreSQL 15 or newer. Use its pooled address for the service and its direct address for the migration.

1. Create an empty database called `ledger`.
2. From your computer, run the migration as the owner. It also creates the role `ledger_app` with the password you choose, and adds the sample data.

   ```bash
   ./mvnw -DskipTests package
   SPRING_PROFILES_ACTIVE=migrate \
   MIGRATION_DATABASE_URL='postgresql://OWNER:...@DIRECT_HOST/ledger?sslmode=require' \
   APP_DB_PASSWORD='a long random password' \
   LEDGER_SEED_DEMO=true \
   java -jar target/ledger-service.jar
   ```

3. Import the repository in Vercel. `vercel.json` selects the container and adds a daily cron job.
4. Set these variables for Production, then deploy:

   | Variable | Value |
   | --- | --- |
   | `DATABASE_URL` | The pooled address with the user `ledger_app` |
   | `LEDGER_WRITE_KEY` | 32 or more random characters. Keep it to yourself. |
   | `LEDGER_READ_KEY` | 32 or more other random characters |
   | `CRON_SECRET` | 32 or more other random characters. Vercel sends it with the cron request. |
   | `PORT` | `8080`. Vercel sends traffic to port 80 unless this is set. |
   | `LEDGER_PUBLIC_OVERVIEW` | `true`, to show the sample data on the front page |

Visitors can only read, so nobody can spoil the demo. Set the function region to the one closest to your database.

On any other container host, the same image works with the same variables. Set `LEDGER_OUTBOX_DRIVER=scheduled` there, and use `/actuator/health` as the health check.

## Limitations

- One ledger for one organization. There are no customers with separate books and no users, only keys.
- Keys come from the environment. Changing one means a restart.
- No currency exchange and no pending transfers.
- Events go to the log. On the free Vercel plan the cron job runs once a day, so they can wait that long.
- A very busy account is a queue: its transfers run one at a time.
- The service is set up for a transaction-mode connection pooler (short transactions, no named prepared statements), but the tests connect to PostgreSQL directly.

## License

[MIT](LICENSE)
