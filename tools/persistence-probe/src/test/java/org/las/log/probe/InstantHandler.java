package org.las.log.probe;

import java.sql.*;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;

public final class InstantHandler extends BaseTypeHandler<Instant> {
    @Override public void setNonNullParameter(PreparedStatement s, int i, Instant value, JdbcType type) throws SQLException {
        s.setObject(i, value.atOffset(ZoneOffset.UTC));
    }
    @Override public Instant getNullableResult(ResultSet row, String name) throws SQLException {
        return instant(row.getObject(name, OffsetDateTime.class));
    }
    @Override public Instant getNullableResult(ResultSet row, int i) throws SQLException {
        return instant(row.getObject(i, OffsetDateTime.class));
    }
    @Override public Instant getNullableResult(CallableStatement row, int i) throws SQLException {
        return instant(row.getObject(i, OffsetDateTime.class));
    }
    private Instant instant(OffsetDateTime value) { return value == null ? null : value.toInstant(); }
}
