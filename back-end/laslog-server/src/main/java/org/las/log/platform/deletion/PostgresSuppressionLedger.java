package org.las.log.platform.deletion;

import java.sql.*;
import java.time.*;
import java.util.*;
import javax.sql.DataSource;

/** Separate database/credentials; schema and independent backup lifecycle are operator-owned. */
public final class PostgresSuppressionLedger implements SuppressionLedger {
    private final DataSource source;private final UUID expected;private final int timeout;
    public PostgresSuppressionLedger(DataSource source,UUID expected,int timeoutSeconds){if(source==null || expected==null || timeoutSeconds<1 || timeoutSeconds>30)throw new IllegalArgumentException("Explicit ledger policy required");this.source=source;this.expected=expected;this.timeout=timeoutSeconds;}
    @Override public Head head(){return query(c->{try(var statement=statement(c,"SELECT ledger_id,head FROM deletion_ledger.identity WHERE singleton")){try(var rows=statement.executeQuery()){if(!rows.next())throw unavailable();var head=new Head(rows.getObject(1,UUID.class),rows.getLong(2));if(!expected.equals(head.ledgerId()) || head.sequence()<0 || rows.next())throw unavailable();return head;}}});}
    @Override public Root append(UUID server,Instant time,int version,UUID audit,UUID execution){outside();head();return query(c->{try(var statement=statement(c,"SELECT * FROM deletion_ledger.append_server(?,?,?,?,?)")){statement.setObject(1,server);statement.setObject(2,time.atOffset(ZoneOffset.UTC));statement.setInt(3,version);statement.setObject(4,audit);statement.setObject(5,execution);try(var rows=statement.executeQuery()){if(!rows.next())throw unavailable();var root=root(rows);if(rows.next() || !root.serverId().equals(server) || !root.deletedAt().equals(time) || root.scopeVersion()!=version || !root.auditId().equals(audit) || !root.executionId().equals(execution))throw unavailable();return root;}}});}
    @Override public List<Root> after(long after,long through,int limit){if(after<0 || through<after || limit<1 || limit>100)throw new IllegalArgumentException("Invalid ledger page");return query(c->{try(var statement=statement(c,"SELECT * FROM deletion_ledger.server_roots WHERE sequence>? AND sequence<=? ORDER BY sequence LIMIT ?")){statement.setLong(1,after);statement.setLong(2,through);statement.setInt(3,limit);try(var rows=statement.executeQuery()){var result=new ArrayList<Root>();while(rows.next())result.add(root(rows));return List.copyOf(result);}}});}
    public String database(){return query(c->{try(var statement=statement(c,"SELECT current_database()")){try(var rows=statement.executeQuery()){rows.next();return rows.getString(1);}}});}
    private PreparedStatement statement(Connection connection,String sql)throws SQLException{var statement=connection.prepareStatement(sql);statement.setQueryTimeout(timeout);return statement;}
    private static Root root(ResultSet row)throws SQLException{return new Root(row.getObject("root_id",UUID.class),row.getLong("sequence"),row.getObject("deleted_at",OffsetDateTime.class).toInstant(),row.getInt("scope_version"),row.getObject("audit_id",UUID.class),row.getObject("execution_id",UUID.class));}
    private <T>T query(Sql<T> work){outside();try(var connection=source.getConnection()){return work.run(connection);}catch(SQLException unavailable){throw unavailable();}}
    private static void outside(){if(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive())throw unavailable();}
    private static IllegalStateException unavailable(){return new IllegalStateException("Independent suppression ledger unavailable or inconsistent");}
    @FunctionalInterface private interface Sql<T>{T run(Connection connection)throws SQLException;}
}
