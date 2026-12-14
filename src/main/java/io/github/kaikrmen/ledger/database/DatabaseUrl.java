package io.github.kaikrmen.ledger.database;

import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;

/**
 * Database hosts hand out postgresql://user:password@host/name, which JDBC does not accept.
 * Splitting it here keeps one variable for the whole address, as on every other platform.
 */
record DatabaseUrl(String jdbcUrl, String username, String password) {

    static DatabaseUrl parse(String variable, String value) {
        if (value.isBlank()) {
            throw new IllegalStateException("Refusing to start: " + variable + " is missing.");
        }
        try {
            URI uri = new URI(value);
            String[] user = uri.getRawUserInfo().split(":", 2);
            String port = uri.getPort() == -1 ? "" : ":" + uri.getPort();
            String query = uri.getRawQuery() == null ? "" : "?" + driverOptions(uri.getRawQuery());
            return new DatabaseUrl(
                    "jdbc:postgresql://" + uri.getHost() + port + uri.getRawPath() + query,
                    decode(user[0]),
                    decode(user[1]));
        } catch (URISyntaxException | NullPointerException | ArrayIndexOutOfBoundsException invalid) {
            // The value holds a password, so neither it nor the cause goes into the message.
            throw new IllegalStateException(
                    "Refusing to start: " + variable + " must look like postgresql://user:password@host/database.");
        }
    }

    /** libpq and the JDBC driver spell this option differently. */
    private static String driverOptions(String query) {
        return query.replace("channel_binding=", "channelBinding=");
    }

    private static String decode(String part) {
        return URLDecoder.decode(part.replace("+", "%2B"), StandardCharsets.UTF_8);
    }

    @Override
    public String toString() {
        return jdbcUrl;
    }
}
