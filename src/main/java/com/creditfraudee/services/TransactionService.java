package com.creditfraudee.services;

import com.creditfraudee.models.Transaction;
import com.creditfraudee.utils.FileUtil;
import com.creditfraudee.utils.ValidationUtil;
import com.creditfraudee.controllers.DashboardController;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.sql.*;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

public class TransactionService {
    private static final Logger logger = LoggerFactory.getLogger(TransactionService.class);
    private static TransactionService instance;

    private final DatabaseService databaseService;
    private final ValidationUtil validationUtil;
    private final FileUtil fileUtil;

    private TransactionService() {
        this.databaseService = DatabaseService.getInstance();
        this.validationUtil = ValidationUtil.getInstance();
        this.fileUtil = FileUtil.getInstance();
    }

    public static synchronized TransactionService getInstance() {
        if (instance == null) {
            instance = new TransactionService();
        }
        return instance;
    }

    /**
     * Get transactions with pagination and search criteria
     */
    public List<Transaction> getTransactions(int page, int pageSize, SearchCriteria criteria) throws SQLException {
        StringBuilder sql = new StringBuilder("""
            SELECT * FROM transactions t
            LEFT JOIN customers c ON t.customer_id = c.id
            WHERE 1=1
            """);

        List<Object> parameters = new ArrayList<>();

        // Build WHERE clause based on criteria
        buildWhereClause(sql, parameters, criteria);

        sql.append(" ORDER BY t.transaction_time DESC");
        sql.append(" LIMIT ? OFFSET ?");
        parameters.add(pageSize);
        parameters.add(page * pageSize);

        return databaseService.executeQuery(sql.toString(), rs -> {
            List<Transaction> transactions = new ArrayList<>();
            while (rs.next()) {
                transactions.add(mapTransactionFromResultSet(rs));
            }
            return transactions;
        }, parameters.toArray());
    }

    /**
     * Get all transactions for export (without pagination)
     */
    public List<Transaction> getAllTransactions(SearchCriteria criteria) throws SQLException {
        StringBuilder sql = new StringBuilder("""
            SELECT * FROM transactions t
            LEFT JOIN customers c ON t.customer_id = c.id
            WHERE 1=1
            """);

        List<Object> parameters = new ArrayList<>();
        buildWhereClause(sql, parameters, criteria);
        sql.append(" ORDER BY t.transaction_time DESC");

        return databaseService.executeQuery(sql.toString(), rs -> {
            List<Transaction> transactions = new ArrayList<>();
            while (rs.next()) {
                transactions.add(mapTransactionFromResultSet(rs));
            }
            return transactions;
        }, parameters.toArray());
    }

    /**
     * Get total transaction count with criteria
     */
    public int getTotalTransactionCount(SearchCriteria criteria) throws SQLException {
        StringBuilder sql = new StringBuilder("""
            SELECT COUNT(*) FROM transactions t
            LEFT JOIN customers c ON t.customer_id = c.id
            WHERE 1=1
            """);

        List<Object> parameters = new ArrayList<>();
        buildWhereClause(sql, parameters, criteria);

        return databaseService.executeQuery(sql.toString(), rs -> {
            if (rs.next()) {
                return rs.getInt(1);
            }
            return 0;
        }, parameters.toArray());
    }

    /**
     * Get fraud transaction count
     */
    public long getFraudTransactionCount() throws SQLException {
        return getFraudTransactionCount(new SearchCriteria());
    }

    public long getFraudTransactionCount(SearchCriteria criteria) throws SQLException {
        StringBuilder sql = new StringBuilder("""
            SELECT COUNT(*) FROM transactions t
            LEFT JOIN customers c ON t.customer_id = c.id
            WHERE t.is_fraudulent = true
            """);

        List<Object> parameters = new ArrayList<>();
        buildAdditionalWhereClause(sql, parameters, criteria);

        return databaseService.executeQuery(sql.toString(), rs -> {
            if (rs.next()) {
                return rs.getLong(1);
            }
            return 0L;
        }, parameters.toArray());
    }

    /**
     * Get suspicious transaction count
     */
    public long getSuspiciousTransactionCount() throws SQLException {
        return getSuspiciousTransactionCount(new SearchCriteria());
    }

    public long getSuspiciousTransactionCount(SearchCriteria criteria) throws SQLException {
        StringBuilder sql = new StringBuilder("""
            SELECT COUNT(*) FROM transactions t
            LEFT JOIN customers c ON t.customer_id = c.id
            WHERE t.fraud_score > 0.5 AND t.is_fraudulent = false
            """);

        List<Object> parameters = new ArrayList<>();
        buildAdditionalWhereClause(sql, parameters, criteria);

        return databaseService.executeQuery(sql.toString(), rs -> {
            if (rs.next()) {
                return rs.getLong(1);
            }
            return 0L;
        }, parameters.toArray());
    }

    /**
     * Get total transaction amount
     */
    public BigDecimal getTotalTransactionAmount() throws SQLException {
        return getTotalTransactionAmount(new SearchCriteria());
    }

    public BigDecimal getTotalTransactionAmount(SearchCriteria criteria) throws SQLException {
        StringBuilder sql = new StringBuilder("""
            SELECT COALESCE(SUM(amount), 0) FROM transactions t
            LEFT JOIN customers c ON t.customer_id = c.id
            WHERE 1=1
            """);

        List<Object> parameters = new ArrayList<>();
        buildWhereClause(sql, parameters, criteria);

        return databaseService.executeQuery(sql.toString(), rs -> {
            if (rs.next()) {
                return rs.getBigDecimal(1);
            }
            return BigDecimal.ZERO;
        }, parameters.toArray());
    }

    /**
     * Get recent transactions for dashboard
     */
    public List<DashboardController.TransactionSummary> getRecentTransactions(int limit) throws SQLException {
        String sql = """
            SELECT t.transaction_id, t.customer_name, t.amount, t.status, t.transaction_time
            FROM transactions t
            ORDER BY t.transaction_time DESC
            LIMIT ?
            """;

        return databaseService.executeQuery(sql, rs -> {
            List<DashboardController.TransactionSummary> summaries = new ArrayList<>();
            while (rs.next()) {
                summaries.add(new DashboardController.TransactionSummary(
                        rs.getString("transaction_id"),
                        rs.getString("customer_name"),
                        rs.getBigDecimal("amount"),
                        rs.getString("status"),
                        rs.getTimestamp("transaction_time").toLocalDateTime()
                ));
            }
            return summaries;
        }, limit);
    }

    /**
     * Get active alerts
     */
    public List<String> getActiveAlerts() throws SQLException {
        List<String> alerts = new ArrayList<>();

        // High fraud score transactions in last hour
        String sql1 = """
            SELECT COUNT(*) FROM transactions 
            WHERE fraud_score > 0.8 
            AND transaction_time > NOW() - INTERVAL '1 hour'
            """;

        Long highRiskCount = databaseService.executeQuery(sql1, rs -> {
            if (rs.next()) return rs.getLong(1);
            return 0L;
        });

        if (highRiskCount > 0) {
            alerts.add(String.format("%d تراکنش پرخطر در ساعت گذشته", highRiskCount));
        }

        // Pending manual reviews
        String sql2 = """
            SELECT COUNT(*) FROM fraud_scores 
            WHERE is_manual_review = true 
            AND is_approved IS NULL
            """;

        Long pendingReviews = databaseService.executeQuery(sql2, rs -> {
            if (rs.next()) return rs.getLong(1);
            return 0L;
        });

        if (pendingReviews > 0) {
            alerts.add(String.format("%d تراکنش در انتظار بررسی دستی", pendingReviews));
        }

        // System performance alerts
        String sql3 = """
            SELECT AVG(EXTRACT(EPOCH FROM (processed_time - transaction_time))) as avg_processing_time
            FROM transactions 
            WHERE transaction_time > NOW() - INTERVAL '1 hour'
            """;

        Double avgProcessingTime = databaseService.executeQuery(sql3, rs -> {
            if (rs.next()) return rs.getDouble(1);
            return 0.0;
        });

        if (avgProcessingTime > 5.0) { // More than 5 seconds
            alerts.add(String.format("زمان پردازش بالا: %.1f ثانیه", avgProcessingTime));
        }

        return alerts;
    }

    /**
     * Get fraud trend data for charts
     */
    public Map<String, Integer> getFraudTrendData(int days) throws SQLException {
        String sql = """
            SELECT DATE(transaction_time) as date, COUNT(*) as count
            FROM transactions 
            WHERE is_fraudulent = true 
            AND transaction_time > NOW() - INTERVAL ? DAY
            GROUP BY DATE(transaction_time)
            ORDER BY date
            """;

        return databaseService.executeQuery(sql, rs -> {
            Map<String, Integer> trendData = new LinkedHashMap<>();
            while (rs.next()) {
                String date = rs.getString("date");
                int count = rs.getInt("count");
                trendData.put(date, count);
            }
            return trendData;
        }, days);
    }

    /**
     * Get fraud distribution by type/category
     */
    public Map<String, Integer> getFraudDistribution() throws SQLException {
        String sql = """
            SELECT type, COUNT(*) as count
            FROM transactions 
            WHERE is_fraudulent = true 
            AND transaction_time > NOW() - INTERVAL 30 DAY
            GROUP BY type
            ORDER BY count DESC
            """;

        return databaseService.executeQuery(sql, rs -> {
            Map<String, Integer> distribution = new HashMap<>();
            while (rs.next()) {
                String type = rs.getString("type");
                int count = rs.getInt("count");
                distribution.put(type, count);
            }
            return distribution;
        });
    }

    /**
     * Get transaction volume data
     */
    public Map<String, Integer> getTransactionVolumeData(int days) throws SQLException {
        String sql = """
            SELECT DATE(transaction_time) as date, COUNT(*) as count
            FROM transactions 
            WHERE transaction_time > NOW() - INTERVAL ? DAY
            GROUP BY DATE(transaction_time)
            ORDER BY date
            """;

        return databaseService.executeQuery(sql, rs -> {
            Map<String, Integer> volumeData = new LinkedHashMap<>();
            while (rs.next()) {
                String date = rs.getString("date");
                int count = rs.getInt("count");
                volumeData.put(date, count);
            }
            return volumeData;
        }, days);
    }

    /**
     * Get amount trend data
     */
    public Map<String, BigDecimal> getAmountTrendData(int days) throws SQLException {
        String sql = """
            SELECT DATE(transaction_time) as date, SUM(amount) as total_amount
            FROM transactions 
            WHERE transaction_time > NOW() - INTERVAL ? DAY
            GROUP BY DATE(transaction_time)
            ORDER BY date
            """;

        return databaseService.executeQuery(sql, rs -> {
            Map<String, BigDecimal> amountData = new LinkedHashMap<>();
            while (rs.next()) {
                String date = rs.getString("date");
                BigDecimal amount = rs.getBigDecimal("total_amount");
                amountData.put(date, amount);
            }
            return amountData;
        }, days);
    }

    /**
     * Create new transaction
     */
    public boolean createTransaction(Transaction transaction) throws SQLException {
        // Validate transaction
        ValidationUtil.ValidationResult validation = validationUtil.validateTransaction(transaction);
        if (!validation.isValid()) {
            throw new IllegalArgumentException("Invalid transaction: " + validation.getErrorsAsString());
        }

        String sql = """
            INSERT INTO transactions (transaction_id, customer_id, customer_name, card_number, amount, currency,
                                    type, status, merchant_name, merchant_category, location, country,
                                    transaction_time, processed_time, description, ip_address, user_agent,
                                    device_id, latitude, longitude, authorization_code, response_code)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;

        int result = databaseService.executeUpdate(sql,
                transaction.getTransactionId(),
                transaction.getCustomerId(),
                transaction.getCustomerName(),
                transaction.getCardNumber(),
                transaction.getAmount(),
                transaction.getCurrency(),
                transaction.getType().name(),
                transaction.getStatus().name(),
                transaction.getMerchantName(),
                transaction.getMerchantCategory(),
                transaction.getLocation(),
                transaction.getCountry(),
                Timestamp.valueOf(transaction.getTransactionTime()),
                Timestamp.valueOf(transaction.getProcessedTime()),
                transaction.getDescription(),
                transaction.getIpAddress(),
                transaction.getUserAgent(),
                transaction.getDeviceId(),
                transaction.getLatitude(),
                transaction.getLongitude(),
                transaction.getAuthorizationCode(),
                transaction.getResponseCode()
        );

        return result > 0;
    }

    /**
     * Update transaction
     */
    public boolean updateTransaction(Transaction transaction) throws SQLException {
        // Validate transaction
        ValidationUtil.ValidationResult validation = validationUtil.validateTransaction(transaction);
        if (!validation.isValid()) {
            throw new IllegalArgumentException("Invalid transaction: " + validation.getErrorsAsString());
        }

        String sql = """
            UPDATE transactions SET
                customer_name = ?, amount = ?, currency = ?, type = ?, status = ?,
                merchant_name = ?, merchant_category = ?, location = ?, country = ?,
                description = ?, fraud_score = ?, is_fraudulent = ?, fraud_reason = ?
            WHERE id = ?
            """;

        int result = databaseService.executeUpdate(sql,
                transaction.getCustomerName(),
                transaction.getAmount(),
                transaction.getCurrency(),
                transaction.getType().name(),
                transaction.getStatus().name(),
                transaction.getMerchantName(),
                transaction.getMerchantCategory(),
                transaction.getLocation(),
                transaction.getCountry(),
                transaction.getDescription(),
                transaction.getFraudScore(),
                transaction.isFraudulent(),
                transaction.getFraudReason(),
                transaction.getId()
        );

        return result > 0;
    }

    /**
     * Delete transaction
     */
    public boolean deleteTransaction(Long transactionId) throws SQLException {
        String sql = "DELETE FROM transactions WHERE id = ?";
        int result = databaseService.executeUpdate(sql, transactionId);
        return result > 0;
    }

    /**
     * Perform bulk action on transactions
     */
    public int performBulkAction(String action, List<Transaction> transactions) throws SQLException {
        if (transactions.isEmpty()) {
            return 0;
        }

        return databaseService.executeInTransaction(conn -> {
            int processedCount = 0;

            for (Transaction transaction : transactions) {
                switch (action.toUpperCase()) {
                    case "APPROVE":
                        if (updateTransactionStatus(conn, transaction.getId(),
                                Transaction.TransactionStatus.APPROVED)) {
                            processedCount++;
                        }
                        break;
                    case "DECLINE":
                        if (updateTransactionStatus(conn, transaction.getId(),
                                Transaction.TransactionStatus.DECLINED)) {
                            processedCount++;
                        }
                        break;
                    case "MARK_FRAUD":
                        if (markAsFraud(conn, transaction.getId())) {
                            processedCount++;
                        }
                        break;
                    case "ANALYZE":
                        // This would trigger fraud analysis - placeholder
                        processedCount++;
                        break;
                }
            }

            return processedCount;
        });
    }

    /**
     * Export transactions to Excel
     */
    public void exportToExcel(List<Transaction> transactions, String filePath) throws Exception {
        fileUtil.exportTransactionsToExcel(transactions, filePath);
    }

    /**
     * Export transactions to CSV
     */
    public void exportToCsv(List<Transaction> transactions, String filePath) throws Exception {
        fileUtil.exportTransactionsToCSV(transactions, filePath);
    }

    /**
     * Import transactions from Excel
     */
    public int importFromExcel(String filePath) throws Exception {
        List<Transaction> transactions = fileUtil.readTransactionsFromExcel(filePath);
        return importTransactions(transactions);
    }

    /**
     * Import transactions from CSV
     */
    public int importFromCsv(String filePath) throws Exception {
        List<Transaction> transactions = fileUtil.readTransactionsFromCSV(filePath);
        return importTransactions(transactions);
    }

    // Private helper methods

    private void buildWhereClause(StringBuilder sql, List<Object> parameters, SearchCriteria criteria) {
        if (criteria.getSearchTerm() != null && !criteria.getSearchTerm().isEmpty()) {
            sql.append(" AND (t.transaction_id LIKE ? OR t.customer_name LIKE ? OR t.merchant_name LIKE ?)");
            String searchPattern = "%" + criteria.getSearchTerm() + "%";
            parameters.add(searchPattern);
            parameters.add(searchPattern);
            parameters.add(searchPattern);
        }

        if (criteria.getStatus() != null && !criteria.getStatus().isEmpty()) {
            sql.append(" AND t.status = ?");
            parameters.add(criteria.getStatus());
        }

        if (criteria.getRiskLevel() != null && !criteria.getRiskLevel().isEmpty()) {
            sql.append(" AND t.risk_level = ?");
            parameters.add(criteria.getRiskLevel());
        }

        if (criteria.getFromDate() != null) {
            sql.append(" AND t.transaction_time >= ?");
            parameters.add(Timestamp.valueOf(criteria.getFromDate()));
        }

        if (criteria.getToDate() != null) {
            sql.append(" AND t.transaction_time <= ?");
            parameters.add(Timestamp.valueOf(criteria.getToDate()));
        }

        if (criteria.getMinAmount() != null) {
            sql.append(" AND t.amount >= ?");
            parameters.add(criteria.getMinAmount());
        }

        if (criteria.getMaxAmount() != null) {
            sql.append(" AND t.amount <= ?");
            parameters.add(criteria.getMaxAmount());
        }
    }

    private void buildAdditionalWhereClause(StringBuilder sql, List<Object> parameters, SearchCriteria criteria) {
        if (criteria.getFromDate() != null) {
            sql.append(" AND t.transaction_time >= ?");
            parameters.add(Timestamp.valueOf(criteria.getFromDate()));
        }

        if (criteria.getToDate() != null) {
            sql.append(" AND t.transaction_time <= ?");
            parameters.add(Timestamp.valueOf(criteria.getToDate()));
        }
    }

    private Transaction mapTransactionFromResultSet(ResultSet rs) throws SQLException {
        Transaction transaction = new Transaction();
        transaction.setId(rs.getLong("id"));
        transaction.setTransactionId(rs.getString("transaction_id"));
        transaction.setCustomerId(rs.getLong("customer_id"));
        transaction.setCustomerName(rs.getString("customer_name"));
        transaction.setCardNumber(rs.getString("card_number"));
        transaction.setAmount(rs.getBigDecimal("amount"));
        transaction.setCurrency(rs.getString("currency"));

        String type = rs.getString("type");
        if (type != null) {
            transaction.setType(Transaction.TransactionType.valueOf(type));
        }

        String status = rs.getString("status");
        if (status != null) {
            transaction.setStatus(Transaction.TransactionStatus.valueOf(status));
        }

        transaction.setMerchantName(rs.getString("merchant_name"));
        transaction.setMerchantCategory(rs.getString("merchant_category"));
        transaction.setLocation(rs.getString("location"));
        transaction.setCountry(rs.getString("country"));

        Timestamp txTime = rs.getTimestamp("transaction_time");
        if (txTime != null) {
            transaction.setTransactionTime(txTime.toLocalDateTime());
        }

        Timestamp processedTime = rs.getTimestamp("processed_time");
        if (processedTime != null) {
            transaction.setProcessedTime(processedTime.toLocalDateTime());
        }

        transaction.setDescription(rs.getString("description"));

        Double fraudScore = rs.getDouble("fraud_score");
        if (!rs.wasNull()) {
            transaction.setFraudScore(fraudScore);
        }

        transaction.setFraudulent(rs.getBoolean("is_fraudulent"));
        transaction.setFraudReason(rs.getString("fraud_reason"));
        transaction.setIpAddress(rs.getString("ip_address"));
        transaction.setUserAgent(rs.getString("user_agent"));
        transaction.setDeviceId(rs.getString("device_id"));

        Double lat = rs.getDouble("latitude");
        if (!rs.wasNull()) transaction.setLatitude(lat);

        Double lon = rs.getDouble("longitude");
        if (!rs.wasNull()) transaction.setLongitude(lon);

        transaction.setAuthorizationCode(rs.getString("authorization_code"));
        transaction.setResponseCode(rs.getString("response_code"));
        transaction.setRiskLevel(rs.getString("risk_level"));

        return transaction;
    }

    private boolean updateTransactionStatus(Connection conn, Long transactionId,
                                            Transaction.TransactionStatus status) throws SQLException {
        String sql = "UPDATE transactions SET status = ? WHERE id = ?";
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, status.name());
            stmt.setLong(2, transactionId);
            return stmt.executeUpdate() > 0;
        }
    }

    private boolean markAsFraud(Connection conn, Long transactionId) throws SQLException {
        String sql = "UPDATE transactions SET is_fraudulent = true, status = ? WHERE id = ?";
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, Transaction.TransactionStatus.FRAUD_SUSPECTED.name());
            stmt.setLong(2, transactionId);
            return stmt.executeUpdate() > 0;
        }
    }

    private int importTransactions(List<Transaction> transactions) throws SQLException {
        return databaseService.executeInTransaction(conn -> {
            int importedCount = 0;

            for (Transaction transaction : transactions) {
                try {
                    // Check if transaction already exists
                    if (!transactionExists(conn, transaction.getTransactionId())) {
                        if (insertTransaction(conn, transaction)) {
                            importedCount++;
                        }
                    }
                } catch (Exception e) {
                    logger.warn("Failed to import transaction: {}", transaction.getTransactionId(), e);
                }
            }

            return importedCount;
        });
    }

    private boolean transactionExists(Connection conn, String transactionId) throws SQLException {
        String sql = "SELECT COUNT(*) FROM transactions WHERE transaction_id = ?";
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, transactionId);
            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt(1) > 0;
                }
            }
        }
        return false;
    }

    private boolean insertTransaction(Connection conn, Transaction transaction) throws SQLException {
        String sql = """
            INSERT INTO transactions (transaction_id, customer_id, customer_name, card_number, amount, currency,
                                    type, status, merchant_name, merchant_category, location, country,
                                    transaction_time, processed_time, description, fraud_score, is_fraudulent)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;

        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, transaction.getTransactionId());
            stmt.setObject(2, transaction.getCustomerId());
            stmt.setString(3, transaction.getCustomerName());
            stmt.setString(4, transaction.getCardNumber());
            stmt.setBigDecimal(5, transaction.getAmount());
            stmt.setString(6, transaction.getCurrency());
            stmt.setString(7, transaction.getType() != null ? transaction.getType().name() : null);
            stmt.setString(8, transaction.getStatus() != null ? transaction.getStatus().name() : "PENDING");
            stmt.setString(9, transaction.getMerchantName());
            stmt.setString(10, transaction.getMerchantCategory());
            stmt.setString(11, transaction.getLocation());
            stmt.setString(12, transaction.getCountry());
            stmt.setTimestamp(13, transaction.getTransactionTime() != null ?
                    Timestamp.valueOf(transaction.getTransactionTime()) :
                    Timestamp.valueOf(LocalDateTime.now()));
            stmt.setTimestamp(14, Timestamp.valueOf(LocalDateTime.now()));
            stmt.setString(15, transaction.getDescription());
            stmt.setObject(16, transaction.getFraudScore());
            stmt.setBoolean(17, transaction.isFraudulent());

            return stmt.executeUpdate() > 0;
        }
    }

    // Search criteria class
    public static class SearchCriteria {
        private String searchTerm;
        private String status;
        private String riskLevel;
        private LocalDateTime fromDate;
        private LocalDateTime toDate;
        private BigDecimal minAmount;
        private BigDecimal maxAmount;

        // Getters and setters
        public String getSearchTerm() { return searchTerm; }
        public void setSearchTerm(String searchTerm) { this.searchTerm = searchTerm; }

        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }

        public String getRiskLevel() { return riskLevel; }
        public void setRiskLevel(String riskLevel) { this.riskLevel = riskLevel; }

        public LocalDateTime getFromDate() { return fromDate; }
        public void setFromDate(LocalDateTime fromDate) { this.fromDate = fromDate; }

        public LocalDateTime getToDate() { return toDate; }
        public void setToDate(LocalDateTime toDate) { this.toDate = toDate; }

        public BigDecimal getMinAmount() { return minAmount; }
        public void setMinAmount(BigDecimal minAmount) { this.minAmount = minAmount; }

        public BigDecimal getMaxAmount() { return maxAmount; }
        public void setMaxAmount(BigDecimal maxAmount) { this.maxAmount = maxAmount; }
    }
}