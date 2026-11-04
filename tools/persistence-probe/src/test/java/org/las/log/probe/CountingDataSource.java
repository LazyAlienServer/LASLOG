package org.las.log.probe;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import javax.sql.DataSource;
import org.springframework.jdbc.datasource.DelegatingDataSource;

/** Count executions without collecting bound values or caller data. */
public final class CountingDataSource extends DelegatingDataSource {
    private final ThreadLocal<List<String>> capture = new ThreadLocal<>();
    public CountingDataSource(DataSource source) { super(source); }
    public void startCapture() { capture.set(new ArrayList<>()); }
    public List<String> endCapture() {
        var result = List.copyOf(capture.get());
        capture.remove();
        return result;
    }
    @Override public Connection getConnection() throws SQLException { return wrap(super.getConnection()); }
    @Override public Connection getConnection(String user, String password) throws SQLException {
        return wrap(super.getConnection(user, password));
    }
    private Connection wrap(Connection source) {
        return (Connection) Proxy.newProxyInstance(Connection.class.getClassLoader(), new Class<?>[]{Connection.class},
                (proxy, method, args) -> {
                    try {
                        Object result = method.invoke(source, args);
                        if (!method.getName().equals("prepareStatement")) return result;
                        var statement = (PreparedStatement) result;
                        String sql = (String) args[0];
                        return Proxy.newProxyInstance(PreparedStatement.class.getClassLoader(),
                                new Class<?>[]{PreparedStatement.class}, (p, m, a) -> {
                                    if (m.getName().startsWith("execute") && capture.get() != null) capture.get().add(sql);
                                    try { return m.invoke(statement, a); }
                                    catch (InvocationTargetException e) { throw e.getCause(); }
                                });
                    } catch (InvocationTargetException e) { throw e.getCause(); }
                });
    }
}
