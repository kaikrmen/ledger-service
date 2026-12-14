package io.github.kaikrmen.ledger.database;

import com.zaxxer.hikari.HikariDataSource;
import java.time.Duration;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;

@Configuration(proxyBeanMethods = false)
class PostgresConfig {

    /** A small pool that empties itself: instances are many and short-lived on a serverless host. */
    @Bean
    @Profile("postgres")
    HikariDataSource dataSource(@Value("${ledger.database-url}") String url) {
        return pool(DatabaseUrl.parse("DATABASE_URL", url), 5);
    }

    @Bean
    @Profile("migrate")
    HikariDataSource ownerDataSource(@Value("${ledger.database-url}") String url) {
        return pool(DatabaseUrl.parse("MIGRATION_DATABASE_URL", url), 2);
    }

    /** Refuses a role that could rewrite the history. Runs before the port opens. */
    @Bean
    @Profile("postgres")
    SmartInitializingSingleton requireRestrictedRole(JdbcClient jdbc) {
        return () -> {
            boolean canRewriteHistory = jdbc.sql("select has_table_privilege('postings', 'update, delete')")
                    .query(Boolean.class)
                    .single();
            if (canRewriteHistory) {
                throw new IllegalStateException(
                        "Refusing to start: this database role can change posted entries. Connect as ledger_app.");
            }
        };
    }

    private static HikariDataSource pool(DatabaseUrl url, int size) {
        HikariDataSource pool = new HikariDataSource();
        pool.setJdbcUrl(url.jdbcUrl());
        pool.setUsername(url.username());
        pool.setPassword(url.password());
        pool.setMaximumPoolSize(size);
        pool.setMinimumIdle(0);
        pool.setIdleTimeout(Duration.ofSeconds(10).toMillis());
        pool.setConnectionTimeout(Duration.ofSeconds(10).toMillis());
        // Named prepared statements live on one server connection. A transaction-mode pooler
        // hands out a different one each time, so they must stay off.
        pool.addDataSourceProperty("prepareThreshold", "0");
        return pool;
    }
}
