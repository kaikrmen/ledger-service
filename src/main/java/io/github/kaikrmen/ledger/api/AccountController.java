package io.github.kaikrmen.ledger.api;

import io.github.kaikrmen.ledger.core.Account;
import io.github.kaikrmen.ledger.core.Entry;
import io.github.kaikrmen.ledger.core.Ledger;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/accounts")
@Tag(name = "Accounts")
class AccountController {

    record OpenAccount(
            @NotNull @Pattern(regexp = "[a-z0-9][a-z0-9.-]{0,59}", message = "use a-z, 0-9, dots and hyphens")
            String code,

            @NotBlank @Size(max = 120) String name,
            @NotNull @CurrencyCode String currency,
            boolean overdraftAllowed) {}

    /** {@code nextBefore} is null on the last page. */
    record Statement(List<Entry> entries, Long nextBefore) {}

    private final Ledger ledger;

    AccountController(Ledger ledger) {
        this.ledger = ledger;
    }

    @PostMapping
    @Operation(summary = "Open an account with a balance of zero")
    ResponseEntity<Account> open(@Valid @RequestBody OpenAccount request) {
        Account account =
                ledger.openAccount(request.code(), request.name(), request.currency(), request.overdraftAllowed());
        return ResponseEntity.created(URI.create("/api/v1/accounts/" + account.id()))
                .body(account);
    }

    @GetMapping
    @Operation(summary = "List accounts by currency and code")
    List<Account> list(@RequestParam(defaultValue = "50") @Min(1) @Max(200) int limit) {
        return ledger.accounts(limit);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get an account and its balance")
    Account get(@PathVariable UUID id) {
        return ledger.account(id);
    }

    @GetMapping("/{id}/entries")
    @Operation(summary = "Get the statement of an account, newest first")
    Statement entries(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "" + Long.MAX_VALUE) @Min(1) long before,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int limit) {
        List<Entry> entries = ledger.entries(id, before, limit);
        return new Statement(
                entries, entries.size() < limit ? null : entries.getLast().id());
    }
}
