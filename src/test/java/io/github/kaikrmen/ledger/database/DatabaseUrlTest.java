package io.github.kaikrmen.ledger.database;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class DatabaseUrlTest {

    @Test
    void splitsTheAddressForJdbc() {
        DatabaseUrl url = DatabaseUrl.parse(
                "DATABASE_URL",
                "postgresql://ledger_app:p%40ss+word@pool.example.com:6543/ledger?sslmode=require&channel_binding=require");
        assertThat(url.jdbcUrl())
                .isEqualTo("jdbc:postgresql://pool.example.com:6543/ledger?sslmode=require&channelBinding=require");
        assertThat(url.username()).isEqualTo("ledger_app");
        assertThat(url.password()).isEqualTo("p@ss+word");
    }

    @Test
    void neverRepeatsThePasswordInAnError() {
        for (String value : new String[] {"postgresql://user:hunter2@bad host/db", "hunter2", "postgresql://host/db"}) {
            assertThatThrownBy(() -> DatabaseUrl.parse("DATABASE_URL", value))
                    .hasMessageContaining("DATABASE_URL must look like")
                    .hasMessageNotContaining("hunter2")
                    .hasNoCause();
        }
    }
}
