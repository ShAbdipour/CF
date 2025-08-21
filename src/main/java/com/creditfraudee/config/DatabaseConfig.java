package com.creditfraudee.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sql.DataSource;
import java.io.IOException;
import java.io.InputStream;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Properties;

public class DatabaseConfig {
    private static final Logger logger = LoggerFactory.getLogger(DatabaseConfig.class);
    private static DatabaseConfig instance;
    private HikariDataSource dataSource;
    private Properties dbProperties;

    private DatabaseConfig() {
        loadProperties();
        initializeDataSource();
    }

    public static synchronized DatabaseConfig getInstance() {
        if (instance == null) {
            instance = new DatabaseConfig();
        }
        return instance;
    }

    /**
     * Load database.properties if exists, otherwise set default PostgreSQL config.
     */
    private void loadProperties() {
        dbProperties = new Properties();
        try (InputStream input = getClass().getResourceAsStream("/database.properties")) {
            if (input == null) {
                logger.info("database.properties not found, using default PostgreSQL values");
                setDefaultProperties();
            } else {
                dbProperties.load(input);
                logger.info("Database properties loaded successfully");
            }
        } catch (IOException e) {
            logger.error("Error loading database properties", e);
            setDefaultProperties();
        }
    }

    /**
     * Default PostgreSQL configuration (you can override in database.properties).
     */
    private void setDefaultProperties() {
        dbProperties.setProperty("db.type", "POSTGRESQL");
        dbProperties.setProperty("db.url", "jdbc:postgresql://localhost:5432/frauddetection");
        dbProperties.setProperty("db.username", "postgres");
        dbProperties.setProperty("db.password", "postgres");
        dbProperties.setProperty("db.driver", "org.postgresql.Driver");
        dbProperties.setProperty("db.pool.maximumPoolSize", "20");
        dbProperties.setProperty("db.pool.minimumIdle", "5");
        dbProperties.setProperty("db.pool.connectionTimeout", "30000");
        dbProperties.setProperty("db.pool.idleTimeout", "600000");
        dbProperties.setProperty("db.pool.maxLifetime", "1800000");
    }

    private void initializeDataSource() {
        try {
            HikariConfig config = new HikariConfig();

            // Basic connection settings
            config.setJdbcUrl(dbProperties.getProperty("db.url"));
            config.setUsername(dbProperties.getProperty("db.username"));
            config.setPassword(dbProperties.getProperty("db.password"));
            config.setDriverClassName(dbProperties.getProperty("db.driver"));

            // Pool settings
            config.setMaximumPoolSize(Integer.parseInt(
                    dbProperties.getProperty("db.pool.maximumPoolSize", "20")));
            config.setMinimumIdle(Integer.parseInt(
                    dbProperties.getProperty("db.pool.minimumIdle", "5")));
            config.setConnectionTimeout(Long.parseLong(
                    dbProperties.getProperty("db.pool.connectionTimeout", "30000")));
            config.setIdleTimeout(Long.parseLong(
                    dbProperties.getProperty("db.pool.idleTimeout", "600000")));
            config.setMaxLifetime(Long.parseLong(
                    dbProperties.getProperty("db.pool.maxLifetime", "1800000")));

            // PostgreSQL performance settings
            config.addDataSourceProperty("prepareThreshold", "3");
            config.addDataSourceProperty("preparedStatementCacheQueries", "256");
            config.addDataSourceProperty("preparedStatementCacheSizeMiB", "5");

            // Connection pool name
            config.setPoolName("FraudDetectionCP");

            // Health check query
            config.setConnectionTestQuery("SELECT 1");

            dataSource = new HikariDataSource(config);

            // Initialize schema
            initializeSchema();

            logger.info("PostgreSQL connection pool initialized successfully");

        } catch (Exception e) {
            logger.error("Failed to initialize database connection pool", e);
            throw new RuntimeException("Database initialization failed", e);
        }
    }

    private void initializeSchema() {
        try (Connection conn = getConnection();
             Statement stmt = conn.createStatement()) {

            createUsersTable(stmt);
            createCustomersTable(stmt);
            createTransactionsTable(stmt);
            createFraudScoresTable(stmt);
            createActivityLogsTable(stmt);
            createIndexes(stmt);
            insertDefaultData(stmt);

            logger.info("Database schema initialized successfully");

        } catch (SQLException e) {
            logger.error("Error initializing database schema", e);
            throw new RuntimeException("Schema initialization failed", e);
        }
    }

    private void createUsersTable(Statement stmt) throws SQLException {
        String sql = """
            CREATE TABLE IF NOT EXISTS users (
                id BIGSERIAL PRIMARY KEY,
                username VARCHAR(50) UNIQUE NOT NULL,
                email VARCHAR(100) UNIQUE NOT NULL,
                password VARCHAR(255) NOT NULL,
                first_name VARCHAR(50),
                last_name VARCHAR(50),
                role VARCHAR(20) NOT NULL DEFAULT 'USER',
                active BOOLEAN DEFAULT TRUE,
                created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                last_login TIMESTAMP,
                phone_number VARCHAR(20),
                department VARCHAR(50),
                two_factor_enabled BOOLEAN DEFAULT FALSE,
                profile_image_path VARCHAR(255)
            )
            """;
        stmt.execute(sql);
    }

    private void createCustomersTable(Statement stmt) throws SQLException {
        String sql = """
            CREATE TABLE IF NOT EXISTS customers (
                id BIGSERIAL PRIMARY KEY,
                customer_id VARCHAR(50) UNIQUE NOT NULL,
                first_name VARCHAR(50) NOT NULL,
                last_name VARCHAR(50) NOT NULL,
                email VARCHAR(100),
                phone_number VARCHAR(20),
                date_of_birth DATE,
                national_id VARCHAR(20),
                address TEXT,
                city VARCHAR(50),
                country VARCHAR(50) DEFAULT 'Iran',
                occupation VARCHAR(100),
                monthly_income NUMERIC(15,2),
                risk_profile VARCHAR(20) DEFAULT 'MEDIUM',
                is_blacklisted BOOLEAN DEFAULT FALSE,
                created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                total_transactions INTEGER DEFAULT 0,
                total_transaction_amount NUMERIC(15,2) DEFAULT 0,
                last_transaction_date TIMESTAMP,
                preferred_language VARCHAR(10) DEFAULT 'fa',
                kyc_verified BOOLEAN DEFAULT FALSE,
                account_type VARCHAR(20)
            )
            """;
        stmt.execute(sql);
    }

    private void createTransactionsTable(Statement stmt) throws SQLException {
        String sql = """
            CREATE TABLE IF NOT EXISTS transactions (
                id BIGSERIAL PRIMARY KEY,
                transaction_id VARCHAR(50) UNIQUE NOT NULL,
                customer_id BIGINT,
                customer_name VARCHAR(100),
                card_number VARCHAR(255),
                amount NUMERIC(15,2) NOT NULL,
                currency VARCHAR(10) DEFAULT 'IRR',
                type VARCHAR(20) NOT NULL,
                status VARCHAR(20) DEFAULT 'PENDING',
                merchant_name VARCHAR(100),
                merchant_category VARCHAR(50),
                location VARCHAR(100),
                country VARCHAR(50),
                transaction_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                processed_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                description TEXT,
                fraud_score DOUBLE PRECISION,
                is_fraudulent BOOLEAN DEFAULT FALSE,
                fraud_reason TEXT,
                ip_address VARCHAR(45),
                user_agent TEXT,
                device_id VARCHAR(100),
                latitude DOUBLE PRECISION,
                longitude DOUBLE PRECISION,
                authorization_code VARCHAR(20),
                response_code VARCHAR(10),
                account_balance NUMERIC(15,2),
                days_since_last_transaction INTEGER,
                transaction_count_today INTEGER,
                avg_transaction_amount NUMERIC(15,2),
                risk_level VARCHAR(20),
                CONSTRAINT fk_transactions_customer FOREIGN KEY (customer_id)
                    REFERENCES customers(id) ON DELETE SET NULL
            )
            """;
        stmt.execute(sql);
    }

    private void createFraudScoresTable(Statement stmt) throws SQLException {
        String sql = """
            CREATE TABLE IF NOT EXISTS fraud_scores (
                id BIGSERIAL PRIMARY KEY,
                transaction_id BIGINT NOT NULL,
                algorithm VARCHAR(50) NOT NULL,
                score DOUBLE PRECISION NOT NULL,
                risk_level VARCHAR(20) NOT NULL,
                features TEXT,
                explanation TEXT,
                is_manual_review BOOLEAN DEFAULT FALSE,
                calculated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                model_version VARCHAR(20),
                threshold_value DOUBLE PRECISION,
                is_approved BOOLEAN DEFAULT FALSE,
                reviewer_notes TEXT,
                reviewer_id BIGINT,
                reviewed_at TIMESTAMP,
                CONSTRAINT fk_fraud_scores_tx FOREIGN KEY (transaction_id)
                    REFERENCES transactions(id) ON DELETE CASCADE,
                CONSTRAINT fk_fraud_scores_reviewer FOREIGN KEY (reviewer_id)
                    REFERENCES users(id) ON DELETE SET NULL
            )
            """;
        stmt.execute(sql);
    }

    private void createActivityLogsTable(Statement stmt) throws SQLException {
        String sql = """
            CREATE TABLE IF NOT EXISTS activity_logs (
                id BIGSERIAL PRIMARY KEY,
                user_id BIGINT,
                username VARCHAR(50),
                action VARCHAR(50) NOT NULL,
                entity VARCHAR(50),
                entity_id VARCHAR(50),
                details TEXT,
                ip_address VARCHAR(45),
                user_agent TEXT,
                level VARCHAR(20) DEFAULT 'INFO',
                timestamp TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                session_id VARCHAR(100),
                successful BOOLEAN DEFAULT TRUE,
                error_message TEXT,
                duration BIGINT,
                CONSTRAINT fk_activity_logs_user FOREIGN KEY (user_id)
                    REFERENCES users(id) ON DELETE SET NULL
            )
            """;
        stmt.execute(sql);
    }

    private void createIndexes(Statement stmt) throws SQLException {
        String[] indexes = {
                "CREATE INDEX IF NOT EXISTS idx_transactions_customer_id ON transactions(customer_id)",
                "CREATE INDEX IF NOT EXISTS idx_transactions_time ON transactions(transaction_time)",
                "CREATE INDEX IF NOT EXISTS idx_transactions_status ON transactions(status)",
                "CREATE INDEX IF NOT EXISTS idx_transactions_fraud_score ON transactions(fraud_score)",
                "CREATE INDEX IF NOT EXISTS idx_fraud_scores_transaction_id ON fraud_scores(transaction_id)",
                "CREATE INDEX IF NOT EXISTS idx_activity_logs_user_id ON activity_logs(user_id)",
                "CREATE INDEX IF NOT EXISTS idx_activity_logs_timestamp ON activity_logs(timestamp)",
                "CREATE INDEX IF NOT EXISTS idx_customers_customer_id ON customers(customer_id)",
                "CREATE INDEX IF NOT EXISTS idx_users_username ON users(username)",
                "CREATE INDEX IF NOT EXISTS idx_users_email ON users(email)"
        };

        for (String index : indexes) {
            try {
                stmt.execute(index);
            } catch (SQLException e) {
                logger.debug("Index creation skipped: " + e.getMessage());
            }
        }
    }

    private void insertDefaultData(Statement stmt) throws SQLException {
        String checkAdmin = "SELECT COUNT(*) FROM users WHERE username = 'admin'";
        var rs = stmt.executeQuery(checkAdmin);
        rs.next();
        if (rs.getInt(1) == 0) {
            String insertAdmin = """
                INSERT INTO users (username, email, password, first_name, last_name, role, active) 
                VALUES ('admin', 'admin@frauddetection.com', 
                '$2a$10$N9qo8uLOickgx2ZMRZoMye1IzJjYJOJF8MWjJTNADI.AcZcNKbIga', 
                'مدیر', 'سیستم', 'ADMIN', TRUE)
                """;
            stmt.execute(insertAdmin);
            logger.info("Default admin user created (username: admin, password: secret)");
        }
    }

    public Connection getConnection() throws SQLException {
        if (dataSource == null) {
            throw new SQLException("DataSource is not initialized");
        }
        return dataSource.getConnection();
    }

    public DataSource getDataSource() {
        return dataSource;
    }

    public void close() {
        if (dataSource != null && !dataSource.isClosed()) {
            dataSource.close();
            logger.info("Database connection pool closed");
        }
    }

    public boolean testConnection() {
        try (Connection conn = getConnection()) {
            return conn.isValid(5);
        } catch (SQLException e) {
            logger.error("Database connection test failed", e);
            return false;
        }
    }

    public int getActiveConnections() {
        return dataSource != null ? dataSource.getHikariPoolMXBean().getActiveConnections() : 0;
    }

    public int getIdleConnections() {
        return dataSource != null ? dataSource.getHikariPoolMXBean().getIdleConnections() : 0;
    }
}
