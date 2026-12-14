package io.github.kaikrmen.ledger.security;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Optional;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** All three are required. If one is missing or short, the service does not start. */
@Validated
@ConfigurationProperties("ledger.keys")
record ApiKeys(
        @NotNull @Size(min = 32, message = "LEDGER_WRITE_KEY needs at least 32 characters")
        String write,

        @NotNull @Size(min = 32, message = "LEDGER_READ_KEY needs at least 32 characters")
        String read,

        @NotNull @Size(min = 32, message = "CRON_SECRET needs at least 32 characters")
        String cron) {

    enum Caller {
        WRITER,
        READER,
        CRON
    }

    /**
     * Compares digests with {@link MessageDigest#isEqual} and always checks all three keys, so
     * the time taken does not tell how close a guess was or which key it resembled.
     */
    Optional<Caller> identify(String candidate) {
        byte[] digest = sha256(candidate);
        boolean isWriter = MessageDigest.isEqual(digest, sha256(write));
        boolean isReader = MessageDigest.isEqual(digest, sha256(read));
        boolean isCron = MessageDigest.isEqual(digest, sha256(cron));
        if (isWriter) {
            return Optional.of(Caller.WRITER);
        }
        if (isReader) {
            return Optional.of(Caller.READER);
        }
        return isCron ? Optional.of(Caller.CRON) : Optional.empty();
    }

    /** Keeps keys out of logs and error messages. */
    @Override
    public String toString() {
        return "ApiKeys[hidden]";
    }

    private static byte[] sha256(String text) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
