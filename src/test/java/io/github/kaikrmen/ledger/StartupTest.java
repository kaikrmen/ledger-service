package io.github.kaikrmen.ledger;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;

/** A deployment without its secrets must stop, not run open. */
class StartupTest {

    private static void start(String profile, String setting, String value) {
        Map<String, Object> settings = new HashMap<>(Map.of(
                "server.port", 0,
                "ledger.keys.write", LedgerTest.WRITE_KEY,
                "ledger.keys.read", LedgerTest.READ_KEY,
                "ledger.keys.cron", LedgerTest.CRON_SECRET));
        settings.put(setting, value);
        String[] arguments = settings.entrySet().stream()
                .map(entry -> "--" + entry.getKey() + "=" + entry.getValue())
                .toArray(String[]::new);
        new SpringApplicationBuilder(LedgerApplication.class)
                .profiles(profile)
                .run(arguments)
                .close();
    }

    @Test
    void needsADatabaseAddress() {
        assertThatThrownBy(() -> start("postgres", "ledger.database-url", ""))
                .hasStackTraceContaining("Refusing to start: DATABASE_URL is missing.");
    }

    @Test
    void needsEveryKey() {
        assertThatThrownBy(() -> start("demo", "ledger.keys.write", "short"))
                .hasStackTraceContaining("LEDGER_WRITE_KEY needs at least 32 characters");
        assertThatThrownBy(() -> start("demo", "ledger.keys.read", ""))
                .hasStackTraceContaining("LEDGER_READ_KEY needs at least 32 characters");
        assertThatThrownBy(() -> start("demo", "ledger.keys.cron", ""))
                .hasStackTraceContaining("CRON_SECRET needs at least 32 characters");
    }
}
