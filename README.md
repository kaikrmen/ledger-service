# ledger-service

A double-entry ledger API. It moves money between accounts, never loses a cent, and can prove it.

**Live demo:** https://ledger-service-kl.vercel.app

This is a personal portfolio project by Carmen Cecilia Leon. It is small on purpose, so that every part can be read in one sitting.

![The public page: a market where a scale weighs the accounts against each other](docs/page.png)

## In five minutes

**What it is.** A program that keeps the books for other programs. An app tells it "move 124 euros from Ana to the potter", and it writes that down so that the money can never be counted twice, get lost or be changed later. Accountants have kept books this way for centuries. It is called double entry: whatever leaves one account arrives in another, so everything together always adds up to zero.

**What it is good for.**

- A marketplace that takes money from a buyer, pays the seller and keeps a fee, all in one step.
- An app with a wallet or points, where a nervous customer may press "Pay" three times and must be charged once.
- Any team that has to answer "why is this balance 41.70?" and show every movement behind it.

**Try the live page (one minute).**

1. Open https://ledger-service-kl.vercel.app. If the scale is asleep, give it about five seconds.
2. Scroll to **The book** and press "Sale 1041". The buyer's 124.00 lands on one pan, the seller's 111.60 and the market's 12.40 on the other, and the scale comes back to level.
3. Press "Reversal: Sale 1043". The same sale plays backwards and the money goes home.
4. Check it yourself: every line adds up to 0.00 across, and every column adds up to the balance at the bottom.

**Run it and send a first request.** You need Java 21 and nothing else.

```bash
git clone https://github.com/kaikrmen/ledger-service.git
cd ledger-service
./mvnw spring-boot:run
```

The page is at http://localhost:8080. The console prints three keys. Copy the one called `read` and, in a second terminal, ask for the accounts:

```bash
curl http://localhost:8080/api/v1/accounts -H "Authorization: Bearer PASTE_THE_READ_KEY"
```

You get the same stalls as on the page, as data. To move money, continue with [The API](#the-api).

### En español

**Qué es.** Un programa que lleva las cuentas de otros programas. Una aplicación le dice "pasa 124 euros de Ana a la alfarera" y él lo anota de forma que ese dinero no se pueda contar dos veces, perder ni cambiar después. Es la partida doble de toda la vida: lo que sale de una cuenta llega a otra, así que la suma de todo siempre es cero.

**Para qué sirve.**

- Una tienda en línea que cobra al cliente, le paga a quien vende y se queda con una comisión, todo en un solo paso.
- Una aplicación con saldo o puntos, donde alguien con prisa puede tocar "Pagar" tres veces y hay que cobrarle una sola.
- Cualquier equipo que tenga que explicar por qué un saldo es de 41.70 y mostrar cada movimiento.

**Pruébalo en un minuto.** Abre https://ledger-service-kl.vercel.app/?lang=es. Si la balanza está dormida, espera unos cinco segundos. Baja hasta **El libro** y elige "Sale 1041": lo que paga el cliente cae en un platillo, lo que reciben la vendedora y el mercado cae en el otro, y la balanza vuelve a quedar nivelada. Después elige "Reversal: Sale 1043" y mira cómo la misma venta se deshace.

**Úsalo en tu computadora.** Solo necesitas Java 21. Ejecuta los tres comandos de arriba y abre http://localhost:8080. La consola muestra tres claves: copia la que dice `read` y úsala en el comando `curl` para pedir las cuentas.

## The problem

Storing a balance as a number and changing it is easy to get wrong. A retry pays twice. Two requests spend the same money. A correction overwrites what happened.

This service follows the rule that bookkeepers have used for centuries: money only moves. Every transfer is a set of postings that add up to zero, and nothing is ever edited. On top of that:

- The same request sent twice is carried out once.
- An account cannot go below zero, however many requests arrive together.
- A mistake is corrected by a reversal, and both stay visible.
- Other systems hear about each transfer, even if the service stops at the worst moment.

## The page

The market is drawn in cut paper: SVG made for this project, with no images and no libraries. It is also an honest view of the data.

- **The scale** weighs the accounts against each other. What some are short of is what the others hold. It only smiles when the sum is zero, and if the books were wrong it would stay tilted and say so.
- **The book** puts transfers down and accounts across, so anyone can check the sums in both directions.
- **The movement** is a pure function of time in [`weighing.js`](src/main/resources/static/assets/weighing.js). A reversal is the same function played backwards. With reduced motion, the page shows the final state at once.
- **The language** is English until you choose. All sentences are in one file, and a test fails if one of the two languages misses a line.

![The book: transfers down, accounts across, and zero in the corner](docs/book.png)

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
| `demo` | Sample data and the figures for the public page |
| `resources/static` | The public page: plain HTML, CSS and JavaScript modules, without a build step |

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

There is no rate limit in the service, because a counter in one instance would say little about the others. The figures of the public page have a shared cache time of 30 seconds. The page itself may be served from a cache in front of the service while a sleeping instance starts. For a real limit, add a rule in the firewall of the host.

## Tests

```bash
./mvnw verify                          # compile with warnings as errors, and test
./mvnw spotless:check                  # formatting
node --test src/test/js/page.test.mjs   # page logic and translations (needs Node 24)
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

[MIT](LICENSE). The typefaces Oi and Aleo are under the SIL Open Font License, and their licences are next to the font files.
