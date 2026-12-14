package io.github.kaikrmen.ledger;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ActiveProfilesResolver;

/**
 * Starts the real service on a random port. It runs on H2, or on the PostgreSQL server in
 * LEDGER_TEST_DATABASE_URL, which must be migrated and connected as ledger_app.
 */
@Retention(RetentionPolicy.RUNTIME)
@ActiveProfiles(resolver = LedgerTest.Database.class)
@SpringBootTest(
        classes = LedgerApplication.class,
        webEnvironment = WebEnvironment.RANDOM_PORT,
        properties = {
            "ledger.keys.write=" + LedgerTest.WRITE_KEY,
            "ledger.keys.read=" + LedgerTest.READ_KEY,
            "ledger.keys.cron=" + LedgerTest.CRON_SECRET,
            "ledger.database-url=${LEDGER_TEST_DATABASE_URL:}",
            "ledger.outbox-driver=cron",
            "ledger.public-overview=true",
            "ledger.seed-demo=false"
        })
@interface LedgerTest {

    String WRITE_KEY = "test-write-key-0123456789-0123456789";
    String READ_KEY = "test-read-key-0123456789-0123456789";
    String CRON_SECRET = "test-cron-secret-0123456789-0123456789";

    class Database implements ActiveProfilesResolver {

        static final boolean IS_POSTGRES = System.getenv("LEDGER_TEST_DATABASE_URL") != null;

        @Override
        public String[] resolve(Class<?> testClass) {
            return new String[] {IS_POSTGRES ? "postgres" : "demo"};
        }
    }
}
