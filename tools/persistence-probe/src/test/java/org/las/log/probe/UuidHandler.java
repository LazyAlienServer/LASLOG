package org.las.log.probe;

import java.sql.*;
import java.util.UUID;
import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;

public final class UuidHandler extends BaseTypeHandler<UUID> {
    @Override public void setNonNullParameter(PreparedStatement s, int i, UUID value, JdbcType type) throws SQLException {
        s.setObject(i, value);
    }
    @Override public UUID getNullableResult(ResultSet row, String name) throws SQLException { return row.getObject(name, UUID.class); }
    @Override public UUID getNullableResult(ResultSet row, int i) throws SQLException { return row.getObject(i, UUID.class); }
    @Override public UUID getNullableResult(CallableStatement row, int i) throws SQLException { return row.getObject(i, UUID.class); }
}
