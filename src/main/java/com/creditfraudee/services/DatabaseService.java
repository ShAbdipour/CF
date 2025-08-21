package com.creditfraudee.services;

import com.creditfraudee.config.DatabaseConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sql.DataSource;
import java.sql.*;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class DatabaseService {
    private static final Logger logger = LoggerFactory.getLogger(DatabaseService.class);
    private static DatabaseService instance;

    private final DatabaseConfig databaseConfig;
    private final ScheduledExecutorService scheduler;

    // Database monitoring
    private DatabaseHealth currentHealth;
    private final Map<String, DatabaseMetric> metrics;
    private final List<DatabaseHealthListener> healthListeners;

    private DatabaseService() {
        this.databaseConfig = DatabaseConfig.getInstance();
        this.scheduler = Executors.newScheduledThreadPool(2);
        this.metrics = new HashMap<>();
        this.healthListeners = new ArrayList<>();
        this.currentHealth = new DatabaseHealth();

        startHealthMonitoring();
        startMetricsCollection();
    }

    public static synchronized DatabaseService getInstance() {
        if (instance == null) {
            instance = new DatabaseService();
        }
        return instance;
    }

    /**
     * Get database connection
     */
    public Connection getConnection() throws SQLException {
        return databaseConfig.getConnection();
    }

    /**
     * Get DataSource
     */
    public DataSource getDataSource() {
        return databaseConfig.getDataSource();
    }

    /**
     * Test database connectivity
     */
    public boolean testConnection() {
        return databaseConfig.testConnection();
    }

    /**
     * Execute query with connection management
     */
    public <T> T executeQuery(String sql, ResultSetProcessor<T> processor, Object... parameters) throws SQLException {
        try (Connection conn = getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {

            setParameters(stmt, parameters);

            try (ResultSet rs = stmt.executeQuery()) {
                return processor.process(rs);
            }
        }
    }

    /**
     * Execute update with connection management
     */
    public int executeUpdate(String sql, Object... parameters) throws SQLException {
        try (Connection conn = getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {

            setParameters(stmt, parameters);
            return stmt.executeUpdate();
        }
    }

    /**
     * Execute batch update
     */
    public int[] executeBatch(String sql, List<Object[]> parametersList) throws SQLException {
        try (Connection conn = getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {

            for (Object[] parameters : parametersList) {
                setParameters(stmt, parameters);
                stmt.addBatch();
            }

            return stmt.executeBatch();
        }
    }

    /**
     * Execute in transaction
     */
    public <T> T executeInTransaction(TransactionCallback<T> callback) throws SQLException {
        try (Connection conn = getConnection()) {
            conn.setAutoCommit(false);

            try {
                T result = callback.execute(conn);
                conn.commit();
                return result;
            } catch (Exception e) {
                conn.rollback();
                throw e;
            } finally {
                conn.setAutoCommit(true);
            }
        }
    }

    /**
     * Execute stored procedure
     */
    public void executeStoredProcedure(String procedureName, Object... parameters) throws SQLException {
        String sql = buildCallableStatement(procedureName, parameters.length);

        try (Connection conn = getConnection();
             CallableStatement stmt = conn.prepareCall(sql)) {

            setParameters(stmt, parameters);
            stmt.execute();
        }
    }

    /**
     * Get table row count
     */
    public long getTableRowCount(String tableName) throws SQLException {
        String sql = "SELECT COUNT(*) FROM " + tableName;
        return executeQuery(sql, rs -> {
            if (rs.next()) {
                return rs.getLong(1);
            }
            return 0L;
        });
    }

    /**
     * Get table size in bytes
     */
    public long getTableSize(String tableName) throws SQLException {
        // PostgreSQL specific query
        String sql = """
            SELECT pg_total_relation_size(?) as size
            """;

        return executeQuery(sql, rs -> {
            if (rs.next()) {
                return rs.getLong("size");
            }
            return 0L;
        }, tableName);
    }

    /**
     * Optimize table
     */
    public void optimizeTable(String tableName) throws SQLException {
        // PostgreSQL VACUUM and ANALYZE
        try (Connection conn = getConnection();
             Statement stmt = conn.createStatement()) {

            stmt.execute("VACUUM ANALYZE " + tableName);
            logger.info("Table {} optimized successfully", tableName);
        }
    }

    /**
     * Get database statistics
     */
    public DatabaseStatistics getDatabaseStatistics() throws SQLException {
        DatabaseStatistics stats = new DatabaseStatistics();

        // Get active connections
        stats.setActiveConnections(databaseConfig.getActiveConnections());
        stats.setIdleConnections(databaseConfig.getIdleConnections());

        // Get database size
        String sizeSql = "SELECT pg_database_size(current_database()) as size";
        stats.setDatabaseSize(executeQuery(sizeSql, rs -> {
            if (rs.next()) {
                return rs.getLong("size");
            }
            return 0L;
        }));

        // Get table statistics
        Map<String, Long> tableSizes = getTableSizes();
        stats.setTableSizes(tableSizes);

        // Get transaction statistics
        getTransactionStatistics(stats);

        return stats;
    }

    /**
     * Backup database
     */
    public CompletableFuture<String> backupDatabase(String backupPath) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                // Use pg_dump for PostgreSQL
                ProcessBuilder pb = new ProcessBuilder(
                        "pg_dump",
                        "-h", "localhost",
                        "-p", "5432",
                        "-U", "postgres",
                        "-d", "frauddetection",
                        "-f", backupPath
                );

                Process process = pb.start();
                int exitCode = process.waitFor();

                if (exitCode == 0) {
                    logger.info("Database backup completed: {}", backupPath);
                    return backupPath;
                } else {
                    throw new RuntimeException("Backup failed with exit code: " + exitCode);
                }

            } catch (Exception e) {
                logger.error("Database backup failed", e);
                throw new RuntimeException("Backup failed", e);
            }
        });
    }

    /**
     * Restore database
     */
    public CompletableFuture<Boolean> restoreDatabase(String backupPath) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                // Use pg_restore for PostgreSQL
                ProcessBuilder pb = new ProcessBuilder(
                        "pg_restore",
                        "-h", "localhost",
                        "-p", "5432",
                        "-U", "postgres",
                        "-d", "frauddetection",
                        "-c",
                        backupPath
                );

                Process process = pb.start();
                int exitCode = process.waitFor();

                if (exitCode == 0) {
                    logger.info("Database restore completed: {}", backupPath);
                    return true;
                } else {
                    throw new RuntimeException("Restore failed with exit code: " + exitCode);
                }

            } catch (Exception e) {
                logger.error("Database restore failed", e);
                throw new RuntimeException("Restore failed", e);
            }
        });
    }

    /**
     * Get current database health
     */
    public DatabaseHealth getDatabaseHealth() {
        return currentHealth;
    }

    /**
     * Add health listener
     */
    public void addHealthListener(DatabaseHealthListener listener) {
        healthListeners.add(listener);
    }

    /**
     * Remove health listener
     */
    public void removeHealthListener(DatabaseHealthListener listener) {
        healthListeners.remove(listener);
    }

    /**
     * Get performance metrics
     */
    public Map<String, DatabaseMetric> getMetrics() {
        return new HashMap<>(metrics);
    }

    /**
     * Clean old data
     */
    public int cleanOldData(int daysOld) throws SQLException {
        LocalDateTime cutoffDate = LocalDateTime.now().minusDays(daysOld);

        return executeInTransaction(conn -> {
            int totalDeleted = 0;

            // Clean old activity logs
            String sql = "DELETE FROM activity_logs WHERE timestamp < ?";
            try (PreparedStatement stmt = conn.prepareStatement(sql)) {
                stmt.setTimestamp(1, Timestamp.valueOf(cutoffDate));
                totalDeleted += stmt.executeUpdate();
            }

            // Clean old fraud scores for processed transactions
            sql = """
                DELETE FROM fraud_scores 
                WHERE calculated_at < ? 
                AND transaction_id IN (
                    SELECT id FROM transactions 
                    WHERE status IN ('APPROVED', 'DECLINED') 
                    AND processed_time < ?
                )
                """;
            try (PreparedStatement stmt = conn.prepareStatement(sql)) {
                stmt.setTimestamp(1, Timestamp.valueOf(cutoffDate));
                stmt.setTimestamp(2, Timestamp.valueOf(cutoffDate));
                totalDeleted += stmt.executeUpdate();
            }

            logger.info("Cleaned {} old records", totalDeleted);
            return totalDeleted;
        });
    }

    // Private helper methods

    private void setParameters(PreparedStatement stmt, Object... parameters) throws SQLException {
        for (int i = 0; i < parameters.length; i++) {
            Object param = parameters[i];
            if (param == null) {
                stmt.setNull(i + 1, Types.NULL);
            } else if (param instanceof String) {
                stmt.setString(i + 1, (String) param);
            } else if (param instanceof Integer) {
                stmt.setInt(i + 1, (Integer) param);
            } else if (param instanceof Long) {
                stmt.setLong(i + 1, (Long) param);
            } else if (param instanceof Double) {
                stmt.setDouble(i + 1, (Double) param);
            } else if (param instanceof Boolean) {
                stmt.setBoolean(i + 1, (Boolean) param);
            } else if (param instanceof java.math.BigDecimal) {
                stmt.setBigDecimal(i + 1, (java.math.BigDecimal) param);
            } else if (param instanceof Timestamp) {
                stmt.setTimestamp(i + 1, (Timestamp) param);
            } else if (param instanceof LocalDateTime) {
                stmt.setTimestamp(i + 1, Timestamp.valueOf((LocalDateTime) param));
            } else {
                stmt.setObject(i + 1, param);
            }
        }
    }

    private String buildCallableStatement(String procedureName, int parameterCount) {
        StringBuilder sb = new StringBuilder("{call ");
        sb.append(procedureName);
        if (parameterCount > 0) {
            sb.append("(");
            for (int i = 0; i < parameterCount; i++) {
                if (i > 0) sb.append(",");
                sb.append("?");
            }
            sb.append(")");
        }
        sb.append("}");
        return sb.toString();
    }

    private Map<String, Long> getTableSizes() throws SQLException {
        Map<String, Long> tableSizes = new HashMap<>();

        String sql = """
            SELECT schemaname, tablename, pg_total_relation_size(schemaname||'.'||tablename) as size
            FROM pg_tables 
            WHERE schemaname = 'public'
            """;

        executeQuery(sql, rs -> {
            while (rs.next()) {
                String tableName = rs.getString("tablename");
                long size = rs.getLong("size");
                tableSizes.put(tableName, size);
            }
            return null;
        });

        return tableSizes;
    }

    private void getTransactionStatistics(DatabaseStatistics stats) throws SQLException {
        String sql = """
            SELECT 
                datname,
                xact_commit,
                xact_rollback,
                blks_read,
                blks_hit,
                tup_returned,
                tup_fetched,
                tup_inserted,
                tup_updated,
                tup_deleted
            FROM pg_stat_database 
            WHERE datname = current_database()
            """;

        executeQuery(sql, rs -> {
            if (rs.next()) {
                stats.setCommittedTransactions(rs.getLong("xact_commit"));
                stats.setRolledBackTransactions(rs.getLong("xact_rollback"));
                stats.setBlocksRead(rs.getLong("blks_read"));
                stats.setBlocksHit(rs.getLong("blks_hit"));
                stats.setTuplesReturned(rs.getLong("tup_returned"));
                stats.setTuplesFetched(rs.getLong("tup_fetched"));
                stats.setTuplesInserted(rs.getLong("tup_inserted"));
                stats.setTuplesUpdated(rs.getLong("tup_updated"));
                stats.setTuplesDeleted(rs.getLong("tup_deleted"));
            }
            return null;
        });
    }

    private void startHealthMonitoring() {
        scheduler.scheduleAtFixedRate(() -> {
            try {
                DatabaseHealth newHealth = checkDatabaseHealth();

                if (!newHealth.equals(currentHealth)) {
                    DatabaseHealth oldHealth = currentHealth;
                    currentHealth = newHealth;

                    // Notify listeners
                    for (DatabaseHealthListener listener : healthListeners) {
                        try {
                            listener.onHealthChanged(oldHealth, newHealth);
                        } catch (Exception e) {
                            logger.error("Error notifying health listener", e);
                        }
                    }
                }

            } catch (Exception e) {
                logger.error("Error during health monitoring", e);
            }
        }, 0, 30, TimeUnit.SECONDS);
    }

    private void startMetricsCollection() {
        scheduler.scheduleAtFixedRate(() -> {
            try {
                collectMetrics();
            } catch (Exception e) {
                logger.error("Error collecting metrics", e);
            }
        }, 0, 60, TimeUnit.SECONDS);
    }

    private DatabaseHealth checkDatabaseHealth() {
        DatabaseHealth health = new DatabaseHealth();

        try {
            // Test connectivity
            boolean isConnected = testConnection();
            health.setConnected(isConnected);

            if (!isConnected) {
                health.setStatus(DatabaseHealth.Status.CRITICAL);
                health.addIssue("Database connection failed");
                return health;
            }

            // Check connection pool
            int activeConnections = databaseConfig.getActiveConnections();
            int maxConnections = 20; // from config
            double connectionUsage = (double) activeConnections / maxConnections;

            health.setConnectionUsage(connectionUsage);

            if (connectionUsage > 0.9) {
                health.setStatus(DatabaseHealth.Status.WARNING);
                health.addIssue("High connection pool usage: " + (connectionUsage * 100) + "%");
            }

            // Check response time
            long startTime = System.currentTimeMillis();
            executeQuery("SELECT 1", rs -> rs.next());
            long responseTime = System.currentTimeMillis() - startTime;

            health.setResponseTime(responseTime);

            if (responseTime > 1000) {
                health.setStatus(DatabaseHealth.Status.WARNING);
                health.addIssue("Slow response time: " + responseTime + "ms");
            }

            // Check disk space (simplified)
            DatabaseStatistics stats = getDatabaseStatistics();
            health.setDatabaseSize(stats.getDatabaseSize());

            if (health.getStatus() == DatabaseHealth.Status.UNKNOWN) {
                health.setStatus(DatabaseHealth.Status.HEALTHY);
            }

        } catch (Exception e) {
            health.setStatus(DatabaseHealth.Status.CRITICAL);
            health.addIssue("Health check failed: " + e.getMessage());
        }

        health.setLastCheck(LocalDateTime.now());
        return health;
    }

    private void collectMetrics() throws SQLException {
        // Query execution time metric
        long startTime = System.nanoTime();
        executeQuery("SELECT COUNT(*) FROM transactions", rs -> rs.next());
        long queryTime = System.nanoTime() - startTime;

        metrics.put("avg_query_time", new DatabaseMetric("Average Query Time",
                queryTime / 1_000_000.0, "ms"));

        // Connection pool metrics
        metrics.put("active_connections", new DatabaseMetric("Active Connections",
                databaseConfig.getActiveConnections(), "count"));
        metrics.put("idle_connections", new DatabaseMetric("Idle Connections",
                databaseConfig.getIdleConnections(), "count"));

        // Database size metrics
        DatabaseStatistics stats = getDatabaseStatistics();
        metrics.put("database_size", new DatabaseMetric("Database Size",
                stats.getDatabaseSize() / (1024.0 * 1024.0), "MB"));

        // Transaction metrics
        metrics.put("committed_transactions", new DatabaseMetric("Committed Transactions",
                stats.getCommittedTransactions(), "count"));
        metrics.put("rollback_rate", new DatabaseMetric("Rollback Rate",
                calculateRollbackRate(stats), "%"));
    }

    private double calculateRollbackRate(DatabaseStatistics stats) {
        long total = stats.getCommittedTransactions() + stats.getRolledBackTransactions();
        if (total == 0) return 0.0;
        return (double) stats.getRolledBackTransactions() / total * 100;
    }

    public void shutdown() {
        scheduler.shutdown();
        databaseConfig.close();
    }

    // Functional interfaces and classes

    @FunctionalInterface
    public interface ResultSetProcessor<T> {
        T process(ResultSet rs) throws SQLException;
    }

    @FunctionalInterface
    public interface TransactionCallback<T> {
        T execute(Connection conn) throws SQLException;
    }

    public interface DatabaseHealthListener {
        void onHealthChanged(DatabaseHealth oldHealth, DatabaseHealth newHealth);
    }

    public static class DatabaseStatistics {
        private int activeConnections;
        private int idleConnections;
        private long databaseSize;
        private Map<String, Long> tableSizes;
        private long committedTransactions;
        private long rolledBackTransactions;
        private long blocksRead;
        private long blocksHit;
        private long tuplesReturned;
        private long tuplesFetched;
        private long tuplesInserted;
        private long tuplesUpdated;
        private long tuplesDeleted;

        // Getters and setters
        public int getActiveConnections() { return activeConnections; }
        public void setActiveConnections(int activeConnections) { this.activeConnections = activeConnections; }

        public int getIdleConnections() { return idleConnections; }
        public void setIdleConnections(int idleConnections) { this.idleConnections = idleConnections; }

        public long getDatabaseSize() { return databaseSize; }
        public void setDatabaseSize(long databaseSize) { this.databaseSize = databaseSize; }

        public Map<String, Long> getTableSizes() { return tableSizes; }
        public void setTableSizes(Map<String, Long> tableSizes) { this.tableSizes = tableSizes; }

        public long getCommittedTransactions() { return committedTransactions; }
        public void setCommittedTransactions(long committedTransactions) { this.committedTransactions = committedTransactions; }

        public long getRolledBackTransactions() { return rolledBackTransactions; }
        public void setRolledBackTransactions(long rolledBackTransactions) { this.rolledBackTransactions = rolledBackTransactions; }

        public long getBlocksRead() { return blocksRead; }
        public void setBlocksRead(long blocksRead) { this.blocksRead = blocksRead; }

        public long getBlocksHit() { return blocksHit; }
        public void setBlocksHit(long blocksHit) { this.blocksHit = blocksHit; }

        public long getTuplesReturned() { return tuplesReturned; }
        public void setTuplesReturned(long tuplesReturned) { this.tuplesReturned = tuplesReturned; }

        public long getTuplesFetched() { return tuplesFetched; }
        public void setTuplesFetched(long tuplesFetched) { this.tuplesFetched = tuplesFetched; }

        public long getTuplesInserted() { return tuplesInserted; }
        public void setTuplesInserted(long tuplesInserted) { this.tuplesInserted = tuplesInserted; }

        public long getTuplesUpdated() { return tuplesUpdated; }
        public void setTuplesUpdated(long tuplesUpdated) { this.tuplesUpdated = tuplesUpdated; }

        public long getTuplesDeleted() { return tuplesDeleted; }
        public void setTuplesDeleted(long tuplesDeleted) { this.tuplesDeleted = tuplesDeleted; }
    }

    public static class DatabaseHealth {
        public enum Status { HEALTHY, WARNING, CRITICAL, UNKNOWN }

        private Status status = Status.UNKNOWN;
        private boolean connected = false;
        private double connectionUsage = 0.0;
        private long responseTime = 0;
        private long databaseSize = 0;
        private LocalDateTime lastCheck;
        private List<String> issues = new ArrayList<>();

        public Status getStatus() { return status; }
        public void setStatus(Status status) { this.status = status; }

        public boolean isConnected() { return connected; }
        public void setConnected(boolean connected) { this.connected = connected; }

        public double getConnectionUsage() { return connectionUsage; }
        public void setConnectionUsage(double connectionUsage) { this.connectionUsage = connectionUsage; }

        public long getResponseTime() { return responseTime; }
        public void setResponseTime(long responseTime) { this.responseTime = responseTime; }

        public long getDatabaseSize() { return databaseSize; }
        public void setDatabaseSize(long databaseSize) { this.databaseSize = databaseSize; }

        public LocalDateTime getLastCheck() { return lastCheck; }
        public void setLastCheck(LocalDateTime lastCheck) { this.lastCheck = lastCheck; }

        public List<String> getIssues() { return issues; }
        public void addIssue(String issue) { this.issues.add(issue); }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof DatabaseHealth)) return false;
            DatabaseHealth that = (DatabaseHealth) o;
            return connected == that.connected &&
                    Double.compare(that.connectionUsage, connectionUsage) == 0 &&
                    responseTime == that.responseTime &&
                    status == that.status;
        }

        @Override
        public int hashCode() {
            return Objects.hash(status, connected, connectionUsage, responseTime);
        }
    }

    public static class DatabaseMetric {
        private final String name;
        private final double value;
        private final String unit;
        private final LocalDateTime timestamp;

        public DatabaseMetric(String name, double value, String unit) {
            this.name = name;
            this.value = value;
            this.unit = unit;
            this.timestamp = LocalDateTime.now();
        }

        public String getName() { return name; }
        public double getValue() { return value; }
        public String getUnit() { return unit; }
        public LocalDateTime getTimestamp() { return timestamp; }
    }
}