-- The running service connects as ledger_app. It can add to the history and read it,
-- and the only existing values it can change are balances and outbox progress.
do $$
begin
  if not exists (select from pg_roles where rolname = 'ledger_app') then
    create role ledger_app nologin;
  end if;
end $$;

grant usage on schema public to ledger_app;
grant select, insert on transfers, postings to ledger_app;
grant select, insert, update (balance_minor) on accounts to ledger_app;
grant select, insert, update (attempts, published_at) on outbox_events to ledger_app;

-- Grants do not bind the owner, so triggers close the history to the owner as well.
create function refuse_history_change() returns trigger language plpgsql as $$
begin
  raise exception 'ledger history is append-only: post a reversal instead'
    using errcode = 'restrict_violation';
end $$;

create trigger transfers_append_only before update or delete or truncate on transfers
  for each statement execute function refuse_history_change();
create trigger postings_append_only before update or delete or truncate on postings
  for each statement execute function refuse_history_change();

-- Checked at commit, when all postings of the transfer are in place.
create function require_balanced_transfer() returns trigger language plpgsql as $$
begin
  if (select sum(amount_minor) from postings where transfer_id = new.transfer_id) <> 0 then
    raise exception 'transfer % does not add up to zero', new.transfer_id
      using errcode = 'check_violation';
  end if;
  return null;
end $$;

create constraint trigger postings_balanced after insert on postings
  deferrable initially deferred
  for each row execute function require_balanced_transfer();
