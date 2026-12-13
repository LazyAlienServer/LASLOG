package org.las.log.platform.deletion;

import java.sql.*;
import java.time.*;
import java.util.*;
import javax.sql.DataSource;

/** Independent operator-owned database. Format 2 must be explicitly upgraded, never accepted. */
public final class PostgresSuppressionLedger implements SuppressionLedger {
    private final DataSource source;
    private final UUID expected;
    private final int timeout;

    public PostgresSuppressionLedger(DataSource source, UUID expected, int timeoutSeconds) {
        if (source == null || expected == null || timeoutSeconds < 1 || timeoutSeconds > 30)
            throw new IllegalArgumentException("Explicit ledger policy required");
        this.source = source;
        this.expected = expected;
        timeout = timeoutSeconds;
    }

    @Override
    public Head head() {
        return query(
                c -> {
                    try (var statement =
                                    statement(
                                            c,
                                            "SELECT ledger_id,head FROM deletion_ledger.identity WHERE singleton AND format_version=3");
                            var rows = statement.executeQuery()) {
                        if (!rows.next()) throw unavailable();
                        var head = new Head(rows.getObject(1, UUID.class), rows.getLong(2));
                        if (!expected.equals(head.ledgerId()) || head.sequence() < 0 || rows.next())
                            throw unavailable();
                        return head;
                    }
                });
    }

    @Override
    public Root append(
            Kind kind,
            UUID rootId,
            Instant at,
            int version,
            UUID audit,
            UUID execution,
            String ownerType) {
        outside();
        new Root(kind, rootId, 0, at, version, audit, execution, ownerType);
        head();
        return query(
                c -> {
                    try (var statement =
                            statement(
                                    c,
                                    "SELECT * FROM deletion_ledger.append_root(?,?,?,?,?,?,?)")) {
                        statement.setString(1, kind.name());
                        statement.setObject(2, rootId);
                        statement.setObject(3, at.atOffset(ZoneOffset.UTC));
                        statement.setInt(4, version);
                        statement.setObject(5, audit);
                        statement.setObject(6, execution);
                        statement.setString(7, ownerType);
                        try (var rows = statement.executeQuery()) {
                            if (!rows.next()) throw unavailable();
                            var root = root(rows);
                            if (rows.next()
                                    || root.sequence() < 1
                                    || root.kind() != kind
                                    || !root.rootId().equals(rootId)
                                    || !root.deletedAt().equals(at)
                                    || root.scopeVersion() != version
                                    || !root.auditId().equals(audit)
                                    || !root.executionId().equals(execution)
                                    || !Objects.equals(root.ownerType(), ownerType))
                                throw unavailable();
                            return root;
                        }
                    }
                });
    }

    @Override
    public List<Root> after(long after, long through, int limit) {
        if (after < 0 || through < after || limit < 1 || limit > 100)
            throw new IllegalArgumentException("Invalid ledger page");
        head();
        return query(
                c -> {
                    try (var statement =
                            statement(
                                    c,
                                    "SELECT * FROM deletion_ledger.roots WHERE sequence>? AND sequence<=? ORDER BY sequence LIMIT ?")) {
                        statement.setLong(1, after);
                        statement.setLong(2, through);
                        statement.setInt(3, limit);
                        try (var rows = statement.executeQuery()) {
                            var result = new ArrayList<Root>();
                            while (rows.next()) result.add(root(rows));
                            return List.copyOf(result);
                        }
                    }
                });
    }

    public String database() {
        return query(
                c -> {
                    try (var statement = statement(c, "SELECT current_database()");
                            var rows = statement.executeQuery()) {
                        if (!rows.next()) throw unavailable();
                        return rows.getString(1);
                    }
                });
    }

    private PreparedStatement statement(Connection connection, String sql) throws SQLException {
        var statement = connection.prepareStatement(sql);
        statement.setQueryTimeout(timeout);
        return statement;
    }

    private static Root root(ResultSet row) throws SQLException {
        try {
            return new Root(
                    Kind.valueOf(row.getString("kind")),
                    row.getObject("root_id", UUID.class),
                    row.getLong("sequence"),
                    row.getObject("deleted_at", OffsetDateTime.class).toInstant(),
                    row.getInt("scope_version"),
                    row.getObject("audit_id", UUID.class),
                    row.getObject("execution_id", UUID.class),
                    row.getString("owner_type"));
        } catch (IllegalArgumentException invalid) {
            throw unavailable();
        }
    }

    private <T> T query(Sql<T> work) {
        outside();
        try (var connection = source.getConnection()) {
            return work.run(connection);
        } catch (SQLException unavailable) {
            throw unavailable();
        }
    }

    private static void outside() {
        if (org.springframework.transaction.support.TransactionSynchronizationManager
                .isActualTransactionActive()) throw unavailable();
    }

    private static IllegalStateException unavailable() {
        return new IllegalStateException(
                "Independent suppression ledger unavailable or inconsistent");
    }

    @FunctionalInterface
    private interface Sql<T> {
        T run(Connection connection) throws SQLException;
    }
}
