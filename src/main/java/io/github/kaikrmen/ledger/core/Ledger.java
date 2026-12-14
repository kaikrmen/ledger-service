package io.github.kaikrmen.ledger.core;

import io.github.kaikrmen.ledger.core.LedgerException.Reason;
import io.github.kaikrmen.ledger.core.LedgerRepository.StoredRequest;
import io.github.kaikrmen.ledger.outbox.Outbox;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The rules of the ledger. Each public method is one database transaction. */
@Service
public class Ledger {

    /** The largest whole number that every JSON client can hold exactly (2^53 - 1). */
    public static final long MAX_AMOUNT = 9_007_199_254_740_991L;

    /** {@code replayed} means that the key was used before and nothing new was written. */
    public record Posted(Transfer transfer, boolean replayed) {}

    private final LedgerRepository repository;
    private final Outbox outbox;

    public Ledger(LedgerRepository repository, Outbox outbox) {
        this.repository = repository;
        this.outbox = outbox;
    }

    @Transactional
    public Account openAccount(String code, String name, String currency, boolean overdraftAllowed) {
        UUID id = UUID.randomUUID();
        if (!repository.insertAccount(id, code, name, currency, overdraftAllowed)) {
            throw new LedgerException(Reason.DUPLICATE_ACCOUNT, "An account with the code " + code + " exists.");
        }
        return account(id);
    }

    @Transactional(readOnly = true)
    public Account account(UUID id) {
        return repository.findAccount(id).orElseThrow(() -> notFound("account", id));
    }

    @Transactional(readOnly = true)
    public List<Account> accounts(int limit) {
        return repository.listAccounts(limit);
    }

    @Transactional(readOnly = true)
    public List<Entry> entries(UUID accountId, long before, int limit) {
        account(accountId);
        return repository.entries(accountId, before, limit);
    }

    @Transactional(readOnly = true)
    public Transfer transfer(UUID id) {
        return repository.findTransfer(id).orElseThrow(() -> notFound("transfer", id));
    }

    @Transactional
    public Posted post(NewTransfer request, String idempotencyKey) {
        requireBalanced(request.postings());
        return write(request, null, idempotencyKey);
    }

    /** Corrects a transfer by posting its mirror image. The original stays as it was. */
    @Transactional
    public Posted reverse(UUID transferId, String idempotencyKey) {
        Transfer original = transfer(transferId);
        if (original.reversesId() != null) {
            throw new LedgerException(Reason.NOT_REVERSIBLE, "A reversal cannot be reversed. Post a new transfer.");
        }
        NewTransfer mirror = new NewTransfer(
                "Reversal: " + original.description(),
                original.currency(),
                original.postings().stream().map(Posting::reversed).toList());
        return write(mirror, transferId, idempotencyKey);
    }

    private Posted write(NewTransfer request, UUID reversesId, String idempotencyKey) {
        UUID id = UUID.randomUUID();
        String requestHash = hash(request, reversesId);
        if (!repository.insertTransfer(id, request, reversesId, idempotencyKey, requestHash)) {
            return replay(idempotencyKey, requestHash);
        }

        Set<UUID> accountIds =
                request.postings().stream().map(Posting::accountId).collect(Collectors.toSet());
        Map<UUID, Account> accounts = repository.lockAccounts(accountIds);
        for (Posting posting : request.postings()) {
            Account account = accounts.get(posting.accountId());
            if (account == null) {
                throw notFound("account", posting.accountId());
            }
            repository.setBalance(account.id(), newBalance(account, posting, request.currency()));
            repository.insertPosting(id, posting);
        }

        Transfer transfer = transfer(id);
        outbox.add(reversesId == null ? "transfer.posted" : "transfer.reversed", transfer);
        return new Posted(transfer, false);
    }

    private Posted replay(String idempotencyKey, String requestHash) {
        StoredRequest stored = repository
                .findByIdempotencyKey(idempotencyKey)
                .orElseThrow(() -> new LedgerException(
                        Reason.ALREADY_REVERSED, "This transfer was already reversed with another idempotency key."));
        if (!stored.requestHash().equals(requestHash)) {
            throw new LedgerException(
                    Reason.IDEMPOTENCY_KEY_REUSED, "This idempotency key was used for a different request.");
        }
        return new Posted(transfer(stored.transferId()), true);
    }

    private static long newBalance(Account account, Posting posting, String currency) {
        if (!account.currency().equals(currency)) {
            throw new LedgerException(
                    Reason.CURRENCY_MISMATCH,
                    "Account " + account.code() + " holds " + account.currency() + ", not " + currency + ".");
        }
        long balance = Math.addExact(account.balanceMinor(), posting.amountMinor());
        if (Math.abs(balance) > MAX_AMOUNT) {
            throw new LedgerException(
                    Reason.BALANCE_OUT_OF_RANGE, "Account " + account.code() + " cannot hold this amount.");
        }
        if (balance < 0 && posting.amountMinor() < 0 && !account.overdraftAllowed()) {
            throw new LedgerException(
                    Reason.INSUFFICIENT_FUNDS, "Account " + account.code() + " does not have enough funds.");
        }
        return balance;
    }

    private static void requireBalanced(List<Posting> postings) {
        Set<UUID> accounts = new HashSet<>();
        long sum = 0;
        for (Posting posting : postings) {
            if (!accounts.add(posting.accountId())) {
                throw new LedgerException(Reason.UNBALANCED, "Use each account once per transfer.");
            }
            sum = Math.addExact(sum, posting.amountMinor());
        }
        if (sum != 0) {
            throw new LedgerException(Reason.UNBALANCED, "The postings add up to " + sum + ", not to zero.");
        }
    }

    /** The description is the only free text, so it goes last and cannot imitate another field. */
    private static String hash(NewTransfer request, UUID reversesId) {
        String postings = request.postings().stream()
                .map(posting -> posting.accountId() + "=" + posting.amountMinor())
                .collect(Collectors.joining(","));
        String text = String.join("\n", request.currency(), "" + reversesId, postings, request.description());
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static LedgerException notFound(String what, UUID id) {
        return new LedgerException(Reason.NOT_FOUND, "There is no " + what + " with the id " + id + ".");
    }
}
