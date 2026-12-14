package io.github.kaikrmen.ledger.api;

import io.github.kaikrmen.ledger.core.Ledger;
import io.github.kaikrmen.ledger.core.Ledger.Posted;
import io.github.kaikrmen.ledger.core.NewTransfer;
import io.github.kaikrmen.ledger.core.Posting;
import io.github.kaikrmen.ledger.core.Transfer;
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
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/transfers")
@Tag(name = "Transfers")
class TransferController {

    private static final long MAX_POSTING = 1_000_000_000_000_000L;

    record Line(
            @NotNull UUID accountId,
            @NotNull @Min(-MAX_POSTING) @Max(MAX_POSTING) Long amountMinor) {}

    record PostTransfer(
            @NotBlank @Size(max = 180) String description,
            @NotNull @CurrencyCode String currency,
            @NotNull @Size(min = 2, max = 20) List<@NotNull @Valid Line> postings) {

        NewTransfer toNewTransfer() {
            return new NewTransfer(
                    description,
                    currency,
                    postings.stream()
                            .map(line -> new Posting(line.accountId(), line.amountMinor()))
                            .toList());
        }
    }

    private final Ledger ledger;

    TransferController(Ledger ledger) {
        this.ledger = ledger;
    }

    @PostMapping
    @Operation(
            summary = "Post a transfer",
            description = "Amounts are whole minor units and must add up to zero. Repeating a request with the same "
                    + "Idempotency-Key returns the first result and writes nothing.")
    ResponseEntity<Transfer> post(
            @RequestHeader("Idempotency-Key") @Pattern(regexp = "[\\w.:-]{1,80}") String idempotencyKey,
            @Valid @RequestBody PostTransfer request) {
        return answer(ledger.post(request.toNewTransfer(), idempotencyKey));
    }

    @PostMapping("/{id}/reversal")
    @Operation(summary = "Undo a transfer by posting its mirror image")
    ResponseEntity<Transfer> reverse(
            @PathVariable UUID id,
            @RequestHeader("Idempotency-Key") @Pattern(regexp = "[\\w.:-]{1,80}") String idempotencyKey) {
        return answer(ledger.reverse(id, idempotencyKey));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a transfer and its postings")
    Transfer get(@PathVariable UUID id) {
        return ledger.transfer(id);
    }

    private static ResponseEntity<Transfer> answer(Posted posted) {
        return ResponseEntity.created(
                        URI.create("/api/v1/transfers/" + posted.transfer().id()))
                .header("Idempotent-Replayed", String.valueOf(posted.replayed()))
                .body(posted.transfer());
    }
}
