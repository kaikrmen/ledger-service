package io.github.kaikrmen.ledger.core;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class LedgerRepository {

    record StoredRequest(UUID transferId, String requestHash) {}

    private record TransferPosting(UUID transferId, Posting posting) {}

    private static final RowMapper<Account> ACCOUNT = (row, number) -> new Account(
            uuid(row, "id"),
            row.getString("code"),
            row.getString("name"),
            row.getString("currency"),
            row.getBoolean("overdraft_allowed"),
            row.getLong("balance_minor"),
            instant(row, "created_at"));

    private static final RowMapper<Transfer> TRANSFER_WITHOUT_POSTINGS = (row, number) -> new Transfer(
            uuid(row, "id"),
            row.getString("description"),
            row.getString("currency"),
            uuid(row, "reverses_id"),
            instant(row, "created_at"),
            List.of());

    private static final RowMapper<TransferPosting> POSTING = (row, number) -> new TransferPosting(
            uuid(row, "transfer_id"), new Posting(uuid(row, "account_id"), row.getLong("amount_minor")));

    private static final RowMapper<Entry> ENTRY = (row, number) -> new Entry(
            row.getLong("id"),
            uuid(row, "transfer_id"),
            row.getString("description"),
            row.getLong("amount_minor"),
            instant(row, "created_at"));

    private final JdbcClient jdbc;

    public LedgerRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    boolean insertAccount(UUID id, String code, String name, String currency, boolean overdraftAllowed) {
        String sql = """
                insert into accounts (id, code, name, currency, overdraft_allowed)
                values (?, ?, ?, ?, ?) on conflict do nothing""";
        return jdbc.sql(sql).params(id, code, name, currency, overdraftAllowed).update() == 1;
    }

    Optional<Account> findAccount(UUID id) {
        return jdbc.sql("select * from accounts where id = ?")
                .param(id)
                .query(ACCOUNT)
                .optional();
    }

    public List<Account> listAccounts(int limit) {
        return jdbc.sql("select * from accounts order by currency, code limit ?")
                .param(limit)
                .query(ACCOUNT)
                .list();
    }

    /** Locks in id order. Transfers over the same accounts then queue up instead of deadlocking. */
    Map<UUID, Account> lockAccounts(Collection<UUID> ids) {
        return jdbc
                .sql("select * from accounts where id in (:ids) order by id for update")
                .param("ids", ids)
                .query(ACCOUNT)
                .stream()
                .collect(Collectors.toMap(Account::id, account -> account));
    }

    void setBalance(UUID accountId, long balanceMinor) {
        jdbc.sql("update accounts set balance_minor = ? where id = ?")
                .params(balanceMinor, accountId)
                .update();
    }

    /**
     * Returns false if the idempotency key, or a reversal of the same transfer, already exists.
     * A second request with the same key waits here until the first one commits or rolls back.
     */
    boolean insertTransfer(UUID id, NewTransfer transfer, UUID reversesId, String idempotencyKey, String requestHash) {
        String sql = """
                insert into transfers (id, idempotency_key, request_hash, description, currency, reverses_id)
                values (?, ?, ?, ?, ?, ?) on conflict do nothing""";
        return jdbc.sql(sql)
                        .params(
                                id,
                                idempotencyKey,
                                requestHash,
                                transfer.description(),
                                transfer.currency(),
                                reversesId)
                        .update()
                == 1;
    }

    void insertPosting(UUID transferId, Posting posting) {
        jdbc.sql("insert into postings (transfer_id, account_id, amount_minor) values (?, ?, ?)")
                .params(transferId, posting.accountId(), posting.amountMinor())
                .update();
    }

    Optional<StoredRequest> findByIdempotencyKey(String key) {
        return jdbc.sql("select id, request_hash from transfers where idempotency_key = ?")
                .param(key)
                .query((row, number) -> new StoredRequest(uuid(row, "id"), row.getString("request_hash")))
                .optional();
    }

    Optional<Transfer> findTransfer(UUID id) {
        List<Transfer> found = jdbc.sql("select * from transfers where id = ?")
                .param(id)
                .query(TRANSFER_WITHOUT_POSTINGS)
                .list();
        return withPostings(found).stream().findFirst();
    }

    public List<Transfer> recentTransfers(int limit) {
        return withPostings(jdbc.sql("select * from transfers order by sequence_no desc limit ?")
                .param(limit)
                .query(TRANSFER_WITHOUT_POSTINGS)
                .list());
    }

    /** Newest first. {@code before} is the id of the last entry on the previous page. */
    List<Entry> entries(UUID accountId, long before, int limit) {
        String sql = """
                select p.id, p.transfer_id, t.description, p.amount_minor, t.created_at
                from postings p join transfers t on t.id = p.transfer_id
                where p.account_id = ? and p.id < ?
                order by p.id desc limit ?""";
        return jdbc.sql(sql).params(accountId, before, limit).query(ENTRY).list();
    }

    private List<Transfer> withPostings(List<Transfer> transfers) {
        if (transfers.isEmpty()) {
            return transfers;
        }
        Map<UUID, List<Posting>> postings = jdbc
                .sql("select * from postings where transfer_id in (:ids) order by id")
                .param("ids", transfers.stream().map(Transfer::id).toList())
                .query(POSTING)
                .stream()
                .collect(Collectors.groupingBy(
                        TransferPosting::transferId,
                        Collectors.mapping(TransferPosting::posting, Collectors.toList())));
        return transfers.stream()
                .map(transfer -> new Transfer(
                        transfer.id(),
                        transfer.description(),
                        transfer.currency(),
                        transfer.reversesId(),
                        transfer.createdAt(),
                        postings.get(transfer.id())))
                .toList();
    }

    private static UUID uuid(ResultSet row, String column) throws SQLException {
        return row.getObject(column, UUID.class);
    }

    private static Instant instant(ResultSet row, String column) throws SQLException {
        return row.getObject(column, OffsetDateTime.class).toInstant();
    }
}
