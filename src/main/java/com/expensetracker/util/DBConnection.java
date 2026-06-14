package com.expensetracker.util;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.h2.jdbcx.JdbcDataSource;

import java.io.IOException;
import java.io.InputStream;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.Properties;

/**
 * Provides JDBC Connections from a HikariCP pool.
 *
 * The app first tries the configured SQL Server database. If that is not
 * reachable, it falls back to an embedded H2 database that is seeded with
 * the core schema plus a demo account so the app can still run locally.
 */
public final class DBConnection {

    private static final String CONFIG_FILE = "db.properties";
    private static final HikariDataSource DATA_SOURCE;

    static {
        DATA_SOURCE = buildDataSource();
        Runtime.getRuntime().addShutdownHook(new Thread(DBConnection::shutdown, "hikari-shutdown"));
    }

    private DBConnection() {
    }

    public static Connection getConnection() throws SQLException {
        return DATA_SOURCE.getConnection();
    }

    /** Exposed for diagnostics / tests. */
    public static HikariDataSource dataSource() {
        return DATA_SOURCE;
    }

    public static void shutdown() {
        if (!DATA_SOURCE.isClosed()) {
            DATA_SOURCE.close();
        }
    }

    // --------------------------------------------------------------- setup

    private static HikariDataSource buildDataSource() {
        Properties props = loadProps();

        try {
            return buildPrimaryDataSource(props);
        } catch (RuntimeException ex) {
            System.err.println("[db] primary database unavailable; starting embedded fallback: " + ex.getMessage());
            HikariDataSource embedded = buildEmbeddedDataSource();
            initializeEmbeddedSchema(embedded);
            return embedded;
        }
    }

    private static HikariDataSource buildPrimaryDataSource(Properties props) {
        HikariConfig cfg = new HikariConfig();
        cfg.setJdbcUrl(props.getProperty("db.url"));
        cfg.setUsername(props.getProperty("db.username"));
        cfg.setPassword(props.getProperty("db.password"));
        cfg.setDriverClassName(props.getProperty("db.driver"));

        cfg.setMaximumPoolSize(intProp(props, "pool.maximumPoolSize", 10));
        cfg.setMinimumIdle(intProp(props, "pool.minimumIdle", 2));
        cfg.setConnectionTimeout(longProp(props, "pool.connectionTimeoutMs", 10_000L));
        cfg.setIdleTimeout(longProp(props, "pool.idleTimeoutMs", 600_000L));
        cfg.setMaxLifetime(longProp(props, "pool.maxLifetimeMs", 1_800_000L));
        cfg.setPoolName("ExpenseTrackerPool");

        HikariDataSource ds = new HikariDataSource(cfg);
        try (Connection ignored = ds.getConnection()) {
            return ds;
        } catch (SQLException ex) {
            ds.close();
            throw new RuntimeException("Could not connect to configured database", ex);
        }
    }

    private static HikariDataSource buildEmbeddedDataSource() {
        JdbcDataSource embedded = new JdbcDataSource();
        embedded.setURL("jdbc:h2:mem:expense_tracker;MODE=MSSQLServer;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1;CASE_INSENSITIVE_IDENTIFIERS=TRUE");
        embedded.setUser("sa");
        embedded.setPassword("");

        HikariConfig cfg = new HikariConfig();
        cfg.setDataSource(embedded);
        cfg.setMaximumPoolSize(4);
        cfg.setMinimumIdle(1);
        cfg.setConnectionTimeout(10_000L);
        cfg.setIdleTimeout(600_000L);
        cfg.setMaxLifetime(1_800_000L);
        cfg.setPoolName("ExpenseTrackerEmbeddedPool");
        return new HikariDataSource(cfg);
    }

    private static void initializeEmbeddedSchema(HikariDataSource ds) {
        try (Connection conn = ds.getConnection(); Statement st = conn.createStatement()) {
            for (String sql : EMBEDDED_SCHEMA_SQL) {
                st.execute(sql);
            }

            try (var ps = conn.prepareStatement("SELECT COUNT(*) FROM dbo.Users")) {
                try (var rs = ps.executeQuery()) {
                    if (rs.next() && rs.getInt(1) == 0) {
                        seedEmbeddedData(conn);
                    }
                }
            }
        } catch (SQLException ex) {
            throw new RuntimeException("Failed to initialize embedded database", ex);
        }
    }

    private static void seedEmbeddedData(Connection conn) throws SQLException {
        try (var ps = conn.prepareStatement(
                "INSERT INTO dbo.Users (username, email, password_hash, is_admin, created_at) VALUES (?, ?, ?, ?, ?)")) {
            ps.setString(1, "Manav");
            ps.setString(2, "manav@example.com");
            ps.setString(3, PasswordUtil.hash("M@k020905"));
            ps.setBoolean(4, true);
            ps.setTimestamp(5, Timestamp.valueOf(java.time.LocalDateTime.now()));
            ps.executeUpdate();
        }

        String[][] categories = {
                {"Food", "Groceries, restaurants, snacks"},
                {"Transport", "Fuel, taxi, public transport"},
                {"Entertainment", "Movies, games, subscriptions"},
                {"Utilities", "Electricity, water, internet"},
                {"Healthcare", "Medicines, doctor visits"},
                {"Shopping", "Clothes, gadgets, household"},
                {"Education", "Books, courses, tuition"},
                {"Other", "Miscellaneous"}
        };

        try (var ps = conn.prepareStatement(
                "INSERT INTO dbo.Categories (name, description) VALUES (?, ?)")) {
            for (String[] category : categories) {
                ps.setString(1, category[0]);
                ps.setString(2, category[1]);
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    private static final String[] EMBEDDED_SCHEMA_SQL = new String[] {
            "CREATE SCHEMA IF NOT EXISTS dbo",
            "SET SCHEMA dbo",
            "CREATE TABLE IF NOT EXISTS dbo.Users ("
                    + "user_id INT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY, "
                    + "username VARCHAR(50) NOT NULL UNIQUE, "
                    + "email VARCHAR(100) NOT NULL UNIQUE, "
                    + "password_hash VARCHAR(255) NOT NULL, "
                    + "is_admin BOOLEAN NOT NULL DEFAULT FALSE, "
                    + "created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP)",
            "CREATE TABLE IF NOT EXISTS dbo.Categories ("
                    + "category_id INT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY, "
                    + "name VARCHAR(50) NOT NULL UNIQUE, "
                    + "description VARCHAR(255) NULL)",
            "CREATE TABLE IF NOT EXISTS dbo.Expenses ("
                    + "expense_id INT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY, "
                    + "user_id INT NOT NULL, "
                    + "category_id INT NOT NULL, "
                    + "amount DECIMAL(10, 2) NOT NULL CHECK (amount > 0), "
                    + "description VARCHAR(255) NULL, "
                    + "expense_date DATE NOT NULL, "
                    + "created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP, "
                    + "CONSTRAINT FK_Expenses_Users FOREIGN KEY (user_id) REFERENCES dbo.Users(user_id), "
                    + "CONSTRAINT FK_Expenses_Categories FOREIGN KEY (category_id) REFERENCES dbo.Categories(category_id))",
            "CREATE TABLE IF NOT EXISTS dbo.Budgets ("
                    + "budget_id INT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY, "
                    + "user_id INT NOT NULL, "
                    + "category_id INT NULL, "
                    + "monthly_limit DECIMAL(10, 2) NOT NULL CHECK (monthly_limit > 0), "
                    + "month INT NOT NULL CHECK (month BETWEEN 1 AND 12), "
                    + "year INT NOT NULL, "
                    + "CONSTRAINT FK_Budgets_Users FOREIGN KEY (user_id) REFERENCES dbo.Users(user_id), "
                    + "CONSTRAINT FK_Budgets_Categories FOREIGN KEY (category_id) REFERENCES dbo.Categories(category_id), "
                    + "CONSTRAINT UQ_Budget UNIQUE (user_id, category_id, month, year))",
            "CREATE TABLE IF NOT EXISTS dbo.RecurringExpenses ("
                    + "recurring_id INT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY, "
                    + "user_id INT NOT NULL, "
                    + "category_id INT NOT NULL, "
                    + "amount DECIMAL(10, 2) NOT NULL CHECK (amount > 0), "
                    + "description VARCHAR(255) NULL, "
                    + "cadence VARCHAR(20) NOT NULL CHECK (cadence IN ('DAILY','WEEKLY','MONTHLY')), "
                    + "next_due DATE NOT NULL, "
                    + "last_run DATE NULL, "
                    + "active BOOLEAN NOT NULL DEFAULT TRUE, "
                    + "created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP, "
                    + "CONSTRAINT FK_Recurring_Users FOREIGN KEY (user_id) REFERENCES dbo.Users(user_id), "
                    + "CONSTRAINT FK_Recurring_Categories FOREIGN KEY (category_id) REFERENCES dbo.Categories(category_id))",
            "CREATE TABLE IF NOT EXISTS dbo.PeopleLedger ("
                    + "ledger_id INT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY, "
                    + "user_id INT NOT NULL, "
                    + "person_name VARCHAR(120) NOT NULL, "
                    + "amount DECIMAL(10, 2) NOT NULL CHECK (amount > 0), "
                    + "direction VARCHAR(10) NOT NULL CHECK (direction IN ('GIVE','TAKE')), "
                    + "txn_date DATE NOT NULL, "
                    + "due_date DATE NULL, "
                    + "note VARCHAR(500) NULL, "
                    + "status VARCHAR(10) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','SETTLED')), "
                    + "created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP, "
                    + "settled_at TIMESTAMP NULL, "
                    + "CONSTRAINT FK_Ledger_Users FOREIGN KEY (user_id) REFERENCES dbo.Users(user_id))",
            "CREATE TABLE IF NOT EXISTS dbo.Loans ("
                    + "loan_id INT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY, "
                    + "user_id INT NOT NULL, "
                    + "loan_type VARCHAR(40) NOT NULL, "
                    + "bank_name VARCHAR(120) NOT NULL, "
                    + "principal_amount DECIMAL(14, 2) NOT NULL CHECK (principal_amount > 0), "
                    + "interest_rate DECIMAL(6, 3) NOT NULL CHECK (interest_rate >= 0), "
                    + "tenure_months INT NOT NULL CHECK (tenure_months > 0), "
                    + "start_date DATE NOT NULL, "
                    + "emi_amount DECIMAL(14, 2) NOT NULL CHECK (emi_amount > 0), "
                    + "emis_paid INT NOT NULL DEFAULT 0 CHECK (emis_paid >= 0), "
                    + "last_paid_month CHAR(7) NULL, "
                    + "status VARCHAR(10) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','CLOSED')), "
                    + "note VARCHAR(500) NULL, "
                    + "created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP, "
                    + "CONSTRAINT FK_Loans_Users FOREIGN KEY (user_id) REFERENCES dbo.Users(user_id))",
            "CREATE TABLE IF NOT EXISTS dbo.Investments ("
                    + "investment_id INT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY, "
                    + "user_id INT NOT NULL, "
                    + "asset_name VARCHAR(120) NOT NULL, "
                    + "ticker_symbol VARCHAR(40) NULL, "
                    + "investment_type VARCHAR(40) NOT NULL, "
                    + "quantity DECIMAL(18, 6) NOT NULL CHECK (quantity > 0), "
                    + "purchase_price DECIMAL(14, 4) NOT NULL CHECK (purchase_price > 0), "
                    + "purchase_date DATE NOT NULL, "
                    + "manual_price DECIMAL(14, 4) NULL, "
                    + "note VARCHAR(500) NULL, "
                    + "created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP, "
                    + "CONSTRAINT FK_Investments_Users FOREIGN KEY (user_id) REFERENCES dbo.Users(user_id))",
            "CREATE TABLE IF NOT EXISTS dbo.AuditLog ("
                    + "audit_id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY, "
                    + "user_id INT NULL, "
                    + "action VARCHAR(40) NOT NULL, "
                    + "detail VARCHAR(255) NULL, "
                    + "occurred_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP, "
                    + "CONSTRAINT FK_Audit_Users FOREIGN KEY (user_id) REFERENCES dbo.Users(user_id))",
            "CREATE INDEX IF NOT EXISTS IX_Expenses_User_Date ON dbo.Expenses(user_id, expense_date DESC)",
            "CREATE INDEX IF NOT EXISTS IX_Expenses_Category ON dbo.Expenses(category_id)",
            "CREATE INDEX IF NOT EXISTS IX_Recurring_User_Due ON dbo.RecurringExpenses(user_id, next_due)",
            "CREATE INDEX IF NOT EXISTS IX_Recurring_Due ON dbo.RecurringExpenses(active, next_due)",
            "CREATE INDEX IF NOT EXISTS IX_Ledger_User_Status ON dbo.PeopleLedger(user_id, status)",
            "CREATE INDEX IF NOT EXISTS IX_Ledger_User_Person ON dbo.PeopleLedger(user_id, person_name)",
            "CREATE INDEX IF NOT EXISTS IX_Ledger_User_Date ON dbo.PeopleLedger(user_id, txn_date)",
            "CREATE INDEX IF NOT EXISTS IX_Loans_User ON dbo.Loans(user_id, status)",
            "CREATE INDEX IF NOT EXISTS IX_Loans_StartDate ON dbo.Loans(user_id, start_date DESC)",
            "CREATE INDEX IF NOT EXISTS IX_Investments_User ON dbo.Investments(user_id, purchase_date DESC)",
            "CREATE INDEX IF NOT EXISTS IX_Audit_When ON dbo.AuditLog(occurred_at DESC)",
            "CREATE INDEX IF NOT EXISTS IX_Audit_User_When ON dbo.AuditLog(user_id, occurred_at DESC)"
    };

    private static Properties loadProps() {
        Properties p = new Properties();
        try (InputStream in = DBConnection.class.getClassLoader().getResourceAsStream(CONFIG_FILE)) {
            if (in == null) {
                throw new IllegalStateException("Could not find " + CONFIG_FILE + " on the classpath");
            }
            p.load(in);
            return p;
        } catch (IOException e) {
            throw new RuntimeException("Failed to load " + CONFIG_FILE, e);
        }
    }

    private static int intProp(Properties p, String key, int defaultValue) {
        String v = p.getProperty(key);
        return v == null ? defaultValue : Integer.parseInt(v.trim());
    }

    private static long longProp(Properties p, String key, long defaultValue) {
        String v = p.getProperty(key);
        return v == null ? defaultValue : Long.parseLong(v.trim());
    }
}
