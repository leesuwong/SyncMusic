package syncmusic.db;

import com.zaxxer.hikari.*;

import java.io.*;
import java.nio.file.*;
import java.sql.*;
import java.util.Properties;

/** 서버에서만 사용. 환경변수가 설정 파일보다 우선합니다. */
public final class DBConnection implements AutoCloseable {
    private final String url, user, password;
    private final Properties settings = new Properties();
    private HikariDataSource pool;
    private boolean closed;

    public DBConnection(String url, String user, String password) {
        this.url = url;
        this.user = user;
        this.password = password;
    }

    public static DBConnection fromEnvironment() throws IOException {
        Properties p = new Properties();
        Path file = Path.of(System.getenv().getOrDefault("SYNCMUSIC_DB_CONFIG", "db.properties"));
        if (Files.exists(file))
            try (Reader reader = Files.newBufferedReader(file)) {
                p.load(reader);
            }
        String url =
                setting(p, "SYNCMUSIC_DB_URL", "db.url", "jdbc:mysql://127.0.0.1:3306/syncmusic");
        String user = setting(p, "SYNCMUSIC_DB_USER", "db.user", "syncmusic_app");
        String password = setting(p, "SYNCMUSIC_DB_PASSWORD", "db.password", "");
        if (!url.startsWith("jdbc:mysql:")) throw new IOException("db.url은 jdbc:mysql: 형식이어야 합니다.");
        DBConnection db = new DBConnection(url, user, password);
        db.settings.putAll(p);
        return db;
    }

    private static String setting(Properties p, String env, String key, String fallback) {
        return System.getenv().getOrDefault(env, p.getProperty(key, fallback));
    }

    public Connection open() throws SQLException {
        return dataSource().getConnection();
    }

    public synchronized HikariDataSource dataSource() throws SQLException {
        if (closed) throw new SQLException("DB 연결 풀이 종료됐습니다.");
        if (pool == null) {
            HikariConfig config = new HikariConfig();
            config.setJdbcUrl(url);
            config.setUsername(user);
            config.setPassword(password);
            config.setMaximumPoolSize((int) number("maximumPoolSize", 8));
            config.setMinimumIdle((int) number("minimumIdle", 1));
            config.setConnectionTimeout(number("connectionTimeout", 3000));
            config.setIdleTimeout(number("idleTimeout", 600000));
            config.setMaxLifetime(number("maxLifetime", 1800000));
            config.setLeakDetectionThreshold(number("leakDetectionThreshold", 20000));
            config.setInitializationFailTimeout(-1);
            config.setValidationTimeout(2000);
            config.addDataSourceProperty("connectTimeout", "3000");
            config.addDataSourceProperty("socketTimeout", "10000");
            config.addDataSourceProperty("connectionTimeZone", "UTC");
            config.addDataSourceProperty("forceConnectionTimeZoneToSession", "true");
            config.addDataSourceProperty("characterEncoding", "UTF-8");
            config.addDataSourceProperty("useServerPrepStmts", "true");
            pool = new HikariDataSource(config);
        }
        return pool;
    }

    private long number(String key, long fallback) {
        return Long.parseLong(
                setting(
                        settings,
                        "SYNCMUSIC_POOL_" + key.toUpperCase(java.util.Locale.ROOT),
                        "pool." + key,
                        Long.toString(fallback)));
    }

    @Override
    public synchronized void close() {
        closed = true;
        if (pool != null) pool.close();
    }
}
