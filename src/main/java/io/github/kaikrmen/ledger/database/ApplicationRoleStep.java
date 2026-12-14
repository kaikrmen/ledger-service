package io.github.kaikrmen.ledger.database;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Runs after Flyway in the migrate step and lets the restricted role sign in. */
@Component
@Profile("migrate")
@Order(1)
class ApplicationRoleStep implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(ApplicationRoleStep.class);

    private final JdbcClient jdbc;
    private final String password;

    ApplicationRoleStep(JdbcClient jdbc, @Value("${ledger.app-db-password}") String password) {
        if (password.length() < 16) {
            throw new IllegalStateException("APP_DB_PASSWORD needs at least 16 characters.");
        }
        this.jdbc = jdbc;
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments arguments) {
        // ALTER ROLE takes no parameters, so PostgreSQL quotes the password for us.
        String statement = jdbc.sql("select format('alter role ledger_app login password %L', :password::text)")
                .param("password", password)
                .query(String.class)
                .single();
        jdbc.sql(statement).update();
        log.info("The schema is up to date and ledger_app can sign in.");
    }
}
