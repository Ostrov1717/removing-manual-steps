package com.rentaltracker.support;

import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.DriverManager;
import java.sql.DriverPropertyInfo;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;
import java.util.logging.Logger;

// A JDBC driver that "opens" a fake database and rejects the SQL statements chosen by the test.
//
// Real SQLite never refuses "PRAGMA foreign_keys = ON" on a connection that opened successfully, and it fails
// a CREATE TABLE only for damaged files, so the catch blocks around them cannot be reached with a real
// database. This driver makes them reachable and also counts closed connections (nothing must leak).
//
// While the object is open, the SQLite driver is unregistered and this driver answers the one URL
// "jdbc:sqlite:" + PATH; close() restores the SQLite driver. Use it only in try-with-resources and
// never with parallel test execution (the driver list is global).
public final class FakeJdbc implements Driver, AutoCloseable {

    public static final String PATH = "fake-jdbc-database";
    private static final String URL = "jdbc:sqlite:" + PATH;

    private final Predicate<String> rejectedSql;
    private final List<Driver> hiddenDrivers = new ArrayList<>();
    private final AtomicInteger opened = new AtomicInteger();
    private final AtomicInteger closed = new AtomicInteger();

    private FakeJdbc(Predicate<String> rejectedSql) {
        this.rejectedSql = rejectedSql;
    }

    // `rejectedSql` decides which statements throw SQLException (for example sql -> sql.startsWith("PRAGMA")).
    public static FakeJdbc rejecting(Predicate<String> rejectedSql) throws SQLException {
        FakeJdbc fake = new FakeJdbc(rejectedSql);
        for (Enumeration<Driver> all = DriverManager.getDrivers(); all.hasMoreElements(); ) {
            Driver driver = all.nextElement();
            if (driver.acceptsURL(URL)) {
                fake.hiddenDrivers.add(driver);
            }
        }
        for (Driver driver : fake.hiddenDrivers) {
            DriverManager.deregisterDriver(driver);
        }
        DriverManager.registerDriver(fake);
        return fake;
    }

    public int openedConnections() {
        return opened.get();
    }

    public int closedConnections() {
        return closed.get();
    }

    @Override
    public void close() throws SQLException {
        DriverManager.deregisterDriver(this);
        for (Driver driver : hiddenDrivers) {
            DriverManager.registerDriver(driver);
        }
    }

    // ---------- java.sql.Driver ----------

    @Override
    public Connection connect(String url, Properties info) {
        if (!URL.equals(url)) {
            return null;   // "not my URL", as the Driver contract requires
        }
        opened.incrementAndGet();
        return (Connection) Proxy.newProxyInstance(FakeJdbc.class.getClassLoader(), new Class<?>[]{Connection.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "createStatement" -> statement();
                    case "close" -> {
                        closed.incrementAndGet();
                        yield null;
                    }
                    default -> throw new UnsupportedOperationException("Connection." + method.getName());
                });
    }

    private Statement statement() {
        return (Statement) Proxy.newProxyInstance(FakeJdbc.class.getClassLoader(), new Class<?>[]{Statement.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "execute" -> {
                        String sql = (String) args[0];
                        if (rejectedSql.test(sql)) {
                            throw new SQLException("rejected by FakeJdbc: " + sql);
                        }
                        yield true;
                    }
                    case "close" -> null;
                    default -> throw new UnsupportedOperationException("Statement." + method.getName());
                });
    }

    @Override
    public boolean acceptsURL(String url) {
        return URL.equals(url);
    }

    @Override
    public DriverPropertyInfo[] getPropertyInfo(String url, Properties info) {
        return new DriverPropertyInfo[0];
    }

    @Override
    public int getMajorVersion() {
        return 1;
    }

    @Override
    public int getMinorVersion() {
        return 0;
    }

    @Override
    public boolean jdbcCompliant() {
        return false;
    }

    @Override
    public Logger getParentLogger() throws SQLFeatureNotSupportedException {
        throw new SQLFeatureNotSupportedException();
    }
}
