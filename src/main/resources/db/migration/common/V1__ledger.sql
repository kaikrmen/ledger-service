-- Amounts are whole minor units (cents, yen). A positive posting raises the balance
-- of its account, a negative one lowers it, and each transfer adds up to zero.

create table accounts (
  id uuid primary key,
  code varchar(60) not null unique,
  name varchar(120) not null,
  currency char(3) not null,
  overdraft_allowed boolean not null,
  balance_minor bigint not null default 0,
  created_at timestamp with time zone not null default current_timestamp,
  constraint no_overdraft check (overdraft_allowed or balance_minor >= 0)
);

create table transfers (
  id uuid primary key,
  sequence_no bigint generated always as identity unique,
  idempotency_key varchar(80) not null unique,
  request_hash char(64) not null,
  description varchar(200) not null,
  currency char(3) not null,
  reverses_id uuid unique references transfers (id),
  created_at timestamp with time zone not null default current_timestamp
);

create table postings (
  id bigint generated always as identity primary key,
  transfer_id uuid not null references transfers (id),
  account_id uuid not null references accounts (id),
  amount_minor bigint not null check (amount_minor <> 0),
  unique (transfer_id, account_id)
);
create index postings_by_account on postings (account_id, id);

create table outbox_events (
  id bigint generated always as identity primary key,
  type varchar(60) not null,
  payload text not null,
  attempts integer not null default 0,
  created_at timestamp with time zone not null default current_timestamp,
  published_at timestamp with time zone
);
create index outbox_pending on outbox_events (published_at, attempts, id);
