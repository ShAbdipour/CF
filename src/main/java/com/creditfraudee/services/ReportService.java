package com.creditfraudee.services;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.sql.*;
import java.time.LocalDateTime;
import java.util.*;

public class ReportService {
    private static final Logger logger = LoggerFactory.getLogger(ReportService.class);
    private static ReportService instance;

    private final DatabaseService databaseService;

    private ReportService() {
        this.databaseService = DatabaseService.getInstance();
    }

    public static synchronized ReportService getInstance() {
        if (instance == null) {
            instance = new ReportService();
        }
        return instance;
    }

    /**
     * Generate comprehensive report data
     */
    public ReportData generateReport(String reportType, LocalDateTime fromDate, LocalDateTime toDate) throws SQLException {
        ReportData data = new ReportData();

        switch (reportType.toLowerCase()) {
            case "گزارش کلی":
                generateGeneralReport(data, fromDate, toDate);
                break;
            case "گزارش تقلبها":
                generateFraudReport(data, fromDate, toDate);
                break;
            case "تحلیل ریسک":
                generateRiskAnalysisReport(data, fromDate, toDate);
                break;
            case "عملکرد سیستم":
                generatePerformanceReport(data, fromDate, toDate);
                break;
            case "تحلیل مشتریان":
                generateCustomerAnalysisReport(data, fromDate, toDate);
                break;
            case "گزارش زمانی":
                generateTimeAnalysisReport(data, fromDate, toDate);
                break;
            default:
                generateGeneralReport(data, fromDate, toDate);
        }

        return data;
    }

    private void generateGeneralReport(ReportData data, LocalDateTime fromDate, LocalDateTime toDate) throws SQLException {
        // Basic transaction statistics
        String sql = """
            SELECT 
                COUNT(*) as total_transactions,
                SUM(CASE WHEN is_fraudulent = true THEN 1 ELSE 0 END) as fraud_detected,
                SUM(CASE WHEN fraud_score > 0.5 AND is_fraudulent = false THEN 1 ELSE 0 END) as suspicious_count,
                SUM(amount) as total_amount,
                AVG(amount) as avg_amount,
                COUNT(DISTINCT customer_id) as unique_customers,
                AVG(fraud_score) as avg_fraud_score
            FROM transactions 
            WHERE transaction_time BETWEEN ? AND ?
            """;

        databaseService.executeQuery(sql, rs -> {
            if (rs.next()) {
                data.setTotalTransactions(rs.getLong("total_transactions"));
                data.setFraudDetected(rs.getLong("fraud_detected"));
                data.setSuspiciousCount(rs.getLong("suspicious_count"));
                data.setTotalAmount(rs.getBigDecimal("total_amount"));
                data.setAvgTransactionAmount(rs.getBigDecimal("avg_amount"));
                data.setUniqueCustomers(rs.getLong("unique_customers"));
                data.setAvgFraudScore(rs.getDouble("avg_fraud_score"));
            }
            return null;
        }, Timestamp.valueOf(fromDate), Timestamp.valueOf(toDate));

        // Calculate fraud rate
        if (data.getTotalTransactions() > 0) {
            data.setFraudRate((double) data.getFraudDetected() / data.getTotalTransactions() * 100);
        }

        // Generate chart data
        data.setFraudTrendData(getFraudTrendData(fromDate, toDate));
        data.setAmountDistribution(getAmountDistribution(fromDate, toDate));
        data.setRiskLevelDistribution(getRiskLevelDistribution(fromDate, toDate));
        data.setTransactionTypeData(getTransactionTypeData(fromDate, toDate));
        data.setTimeAnalysisData(getTimeAnalysisData(fromDate, toDate));

        // Generate detail rows
        data.setDetailRows(getGeneralDetailRows(fromDate, toDate));
    }

    private void generateFraudReport(ReportData data, LocalDateTime fromDate, LocalDateTime toDate) throws SQLException {
        // Fraud-specific statistics
        String sql = """
            SELECT 
                COUNT(*) as total_fraud,
                SUM(amount) as fraud_amount,
                AVG(amount) as avg_fraud_amount,
                COUNT(DISTINCT customer_id) as fraud_customers,
                COUNT(CASE WHEN status = 'FRAUD_SUSPECTED' THEN 1 END) as detected_fraud,
                COUNT(CASE WHEN is_fraudulent = true AND fraud_score < 0.7 THEN 1 END) as false_negatives
            FROM transactions 
            WHERE is_fraudulent = true 
            AND transaction_time BETWEEN ? AND ?
            """;

        databaseService.executeQuery(sql, rs -> {
            if (rs.next()) {
                data.setFraudDetected(rs.getLong("total_fraud"));
                data.setPotentialFraudAmount(rs.getBigDecimal("fraud_amount"));
                data.setAvgFraudAmount(rs.getBigDecimal("avg_fraud_amount"));
                data.setFraudCustomers(rs.getLong("fraud_customers"));
                data.setDetectedFraud(rs.getLong("detected_fraud"));
                data.setFalseNegatives(rs.getLong("false_negatives"));
            }
            return null;
        }, Timestamp.valueOf(fromDate), Timestamp.valueOf(toDate));

        // Calculate detection rate
        if (data.getFraudDetected() > 0) {
            data.setDetectionRate((double) data.getDetectedFraud() / data.getFraudDetected() * 100);
        }

        data.setFraudTrendData(getFraudTrendData(fromDate, toDate));
        data.setDetailRows(getFraudDetailRows(fromDate, toDate));
    }

    private void generateRiskAnalysisReport(ReportData data, LocalDateTime fromDate, LocalDateTime toDate) throws SQLException {
        data.setRiskLevelDistribution(getRiskLevelDistribution(fromDate, toDate));
        data.setDetailRows(getRiskAnalysisDetailRows(fromDate, toDate));
    }

    private void generatePerformanceReport(ReportData data, LocalDateTime fromDate, LocalDateTime toDate) throws SQLException {
        // System performance metrics
        String sql = """
            SELECT 
                AVG(EXTRACT(EPOCH FROM (processed_time - transaction_time))) as avg_processing_time,
                COUNT(CASE WHEN fraud_score IS NOT NULL THEN 1 END) as analyzed_transactions,
                COUNT(*) as total_processed
            FROM transactions 
            WHERE transaction_time BETWEEN ? AND ?
            """;

        databaseService.executeQuery(sql, rs -> {
            if (rs.next()) {
                data.setAvgProcessingTime(rs.getDouble("avg_processing_time") * 1000); // Convert to ms
                data.setAnalyzedTransactions(rs.getLong("analyzed_transactions"));
                data.setTotalTransactions(rs.getLong("total_processed"));
            }
            return null;
        }, Timestamp.valueOf(fromDate), Timestamp.valueOf(toDate));

        // Calculate processing efficiency
        if (data.getTotalTransactions() > 0) {
            data.setProcessingEfficiency((double) data.getAnalyzedTransactions() / data.getTotalTransactions() * 100);
        }

        data.setDetailRows(getPerformanceDetailRows(fromDate, toDate));
    }

    private void generateCustomerAnalysisReport(ReportData data, LocalDateTime fromDate, LocalDateTime toDate) throws SQLException {
        data.setDetailRows(getCustomerAnalysisDetailRows(fromDate, toDate));
    }

    private void generateTimeAnalysisReport(ReportData data, LocalDateTime fromDate, LocalDateTime toDate) throws SQLException {
        data.setTimeAnalysisData(getTimeAnalysisData(fromDate, toDate));
        data.setDetailRows(getTimeAnalysisDetailRows(fromDate, toDate));
    }

    // Helper methods for chart data

    private Map<String, Integer> getFraudTrendData(LocalDateTime fromDate, LocalDateTime toDate) throws SQLException {
        String sql = """
            SELECT DATE(transaction_time) as date, COUNT(*) as count
            FROM transactions 
            WHERE is_fraudulent = true 
            AND transaction_time BETWEEN ? AND ?
            GROUP BY DATE(transaction_time)
            ORDER BY date
            """;

        return databaseService.executeQuery(sql, rs -> {
            Map<String, Integer> trendData = new LinkedHashMap<>();
            while (rs.next()) {
                trendData.put(rs.getString("date"), rs.getInt("count"));
            }
            return trendData;
        }, Timestamp.valueOf(fromDate), Timestamp.valueOf(toDate));
    }

    private Map<String, Integer> getAmountDistribution(LocalDateTime fromDate, LocalDateTime toDate) throws SQLException {
        String sql = """
            SELECT 
                CASE 
                    WHEN amount < 100000 THEN 'کمتر از ۱۰۰ هزار'
                    WHEN amount < 500000 THEN '۱۰۰-۵۰۰ هزار'
                    WHEN amount < 1000000 THEN '۵۰۰ هزار - ۱ میلیون'
                    WHEN amount < 5000000 THEN '۱-۵ میلیون'
                    ELSE 'بالای ۵ میلیون'
                END as amount_range,
                COUNT(*) as count
            FROM transactions 
            WHERE transaction_time BETWEEN ? AND ?
            GROUP BY 
                CASE 
                    WHEN amount < 100000 THEN 'کمتر از ۱۰۰ هزار'
                    WHEN amount < 500000 THEN '۱۰۰-۵۰۰ هزار'
                    WHEN amount < 1000000 THEN '۵۰۰ هزار - ۱ میلیون'
                    WHEN amount < 5000000 THEN '۱-۵ میلیون'
                    ELSE 'بالای ۵ میلیون'
                END
            ORDER BY MIN(amount)
            """;

        return databaseService.executeQuery(sql, rs -> {
            Map<String, Integer> distribution = new LinkedHashMap<>();
            while (rs.next()) {
                distribution.put(rs.getString("amount_range"), rs.getInt("count"));
            }
            return distribution;
        }, Timestamp.valueOf(fromDate), Timestamp.valueOf(toDate));
    }

    private Map<String, Integer> getRiskLevelDistribution(LocalDateTime fromDate, LocalDateTime toDate) throws SQLException {
        String sql = """
            SELECT 
                CASE 
                    WHEN fraud_score < 0.3 THEN 'پایین'
                    WHEN fraud_score < 0.7 THEN 'متوسط'
                    WHEN fraud_score < 0.9 THEN 'بالا'
                    ELSE 'بحرانی'
                END as risk_level,
                COUNT(*) as count
            FROM transactions 
            WHERE fraud_score IS NOT NULL
            AND transaction_time BETWEEN ? AND ?
            GROUP BY 
                CASE 
                    WHEN fraud_score < 0.3 THEN 'پایین'
                    WHEN fraud_score < 0.7 THEN 'متوسط'
                    WHEN fraud_score < 0.9 THEN 'بالا'
                    ELSE 'بحرانی'
                END
            """;

        return databaseService.executeQuery(sql, rs -> {
            Map<String, Integer> distribution = new HashMap<>();
            while (rs.next()) {
                distribution.put(rs.getString("risk_level"), rs.getInt("count"));
            }
            return distribution;
        }, Timestamp.valueOf(fromDate), Timestamp.valueOf(toDate));
    }

    private Map<String, Map<String, Integer>> getTransactionTypeData(LocalDateTime fromDate, LocalDateTime toDate) throws SQLException {
        String sql = """
            SELECT type, status, COUNT(*) as count
            FROM transactions 
            WHERE transaction_time BETWEEN ? AND ?
            GROUP BY type, status
            ORDER BY type, status
            """;

        return databaseService.executeQuery(sql, rs -> {
            Map<String, Map<String, Integer>> typeData = new HashMap<>();
            while (rs.next()) {
                String type = rs.getString("type");
                String status = rs.getString("status");
                int count = rs.getInt("count");

                typeData.computeIfAbsent(type, k -> new HashMap<>()).put(status, count);
            }
            return typeData;
        }, Timestamp.valueOf(fromDate), Timestamp.valueOf(toDate));
    }

    private Map<String, Integer> getTimeAnalysisData(LocalDateTime fromDate, LocalDateTime toDate) throws SQLException {
        String sql = """
            SELECT EXTRACT(HOUR FROM transaction_time) as hour, COUNT(*) as count
            FROM transactions 
            WHERE transaction_time BETWEEN ? AND ?
            GROUP BY EXTRACT(HOUR FROM transaction_time)
            ORDER BY hour
            """;

        return databaseService.executeQuery(sql, rs -> {
            Map<String, Integer> timeData = new LinkedHashMap<>();
            while (rs.next()) {
                timeData.put(rs.getString("hour"), rs.getInt("count"));
            }
            return timeData;
        }, Timestamp.valueOf(fromDate), Timestamp.valueOf(toDate));
    }

    // Helper methods for detail rows

    private List<ReportRow> getGeneralDetailRows(LocalDateTime fromDate, LocalDateTime toDate) throws SQLException {
        String sql = """
            SELECT 
                type as category,
                COUNT(*) as count,
                SUM(amount) as amount,
                ROUND(COUNT(*) * 100.0 / SUM(COUNT(*)) OVER(), 2) as percentage
            FROM transactions 
            WHERE transaction_time BETWEEN ? AND ?
            GROUP BY type
            ORDER BY count DESC
            """;

        return databaseService.executeQuery(sql, rs -> {
            List<ReportRow> rows = new ArrayList<>();
            while (rs.next()) {
                rows.add(new ReportRow(
                        rs.getString("category"),
                        rs.getInt("count"),
                        rs.getBigDecimal("amount"),
                        rs.getDouble("percentage")
                ));
            }
            return rows;
        }, Timestamp.valueOf(fromDate), Timestamp.valueOf(toDate));
    }

    private List<ReportRow> getFraudDetailRows(LocalDateTime fromDate, LocalDateTime toDate) throws SQLException {
        String sql = """
            SELECT 
                merchant_category as category,
                COUNT(*) as count,
                SUM(amount) as amount,
                ROUND(COUNT(*) * 100.0 / SUM(COUNT(*)) OVER(), 2) as percentage
            FROM transactions 
            WHERE is_fraudulent = true 
            AND transaction_time BETWEEN ? AND ?
            AND merchant_category IS NOT NULL
            GROUP BY merchant_category
            ORDER BY count DESC
            """;

        return databaseService.executeQuery(sql, rs -> {
            List<ReportRow> rows = new ArrayList<>();
            while (rs.next()) {
                rows.add(new ReportRow(
                        rs.getString("category"),
                        rs.getInt("count"),
                        rs.getBigDecimal("amount"),
                        rs.getDouble("percentage")
                ));
            }
            return rows;
        }, Timestamp.valueOf(fromDate), Timestamp.valueOf(toDate));
    }

    private List<ReportRow> getRiskAnalysisDetailRows(LocalDateTime fromDate, LocalDateTime toDate) throws SQLException {
        String sql = """
            SELECT 
                CASE 
                    WHEN fraud_score < 0.3 THEN 'ریسک پایین'
                    WHEN fraud_score < 0.7 THEN 'ریسک متوسط'
                    WHEN fraud_score < 0.9 THEN 'ریسک بالا'
                    ELSE 'ریسک بحرانی'
                END as category,
                COUNT(*) as count,
                SUM(amount) as amount,
                ROUND(COUNT(*) * 100.0 / SUM(COUNT(*)) OVER(), 2) as percentage
            FROM transactions 
            WHERE fraud_score IS NOT NULL
            AND transaction_time BETWEEN ? AND ?
            GROUP BY 
                CASE 
                    WHEN fraud_score < 0.3 THEN 'ریسک پایین'
                    WHEN fraud_score < 0.7 THEN 'ریسک متوسط'
                    WHEN fraud_score < 0.9 THEN 'ریسک بالا'
                    ELSE 'ریسک بحرانی'
                END
            ORDER BY MIN(fraud_score)
            """;

        return databaseService.executeQuery(sql, rs -> {
            List<ReportRow> rows = new ArrayList<>();
            while (rs.next()) {
                rows.add(new ReportRow(
                        rs.getString("category"),
                        rs.getInt("count"),
                        rs.getBigDecimal("amount"),
                        rs.getDouble("percentage")
                ));
            }
            return rows;
        }, Timestamp.valueOf(fromDate), Timestamp.valueOf(toDate));
    }

    private List<ReportRow> getPerformanceDetailRows(LocalDateTime fromDate, LocalDateTime toDate) throws SQLException {
        List<ReportRow> rows = new ArrayList<>();

        // Add system metrics as report rows
        rows.add(new ReportRow("تراکنش‌های پردازش شده", getProcessedTransactionCount(fromDate, toDate),
                BigDecimal.ZERO, 100.0));
        rows.add(new ReportRow("میانگین زمان پردازش", (int) getAverageProcessingTime(fromDate, toDate),
                BigDecimal.ZERO, 0.0));

        return rows;
    }

    private List<ReportRow> getCustomerAnalysisDetailRows(LocalDateTime fromDate, LocalDateTime toDate) throws SQLException {
        String sql = """
            SELECT 
                'مشتریان فعال' as category,
                COUNT(DISTINCT customer_id) as count,
                SUM(amount) as amount,
                100.0 as percentage
            FROM transactions 
            WHERE transaction_time BETWEEN ? AND ?
            """;

        return databaseService.executeQuery(sql, rs -> {
            List<ReportRow> rows = new ArrayList<>();
            if (rs.next()) {
                rows.add(new ReportRow(
                        rs.getString("category"),
                        rs.getInt("count"),
                        rs.getBigDecimal("amount"),
                        rs.getDouble("percentage")
                ));
            }
            return rows;
        }, Timestamp.valueOf(fromDate), Timestamp.valueOf(toDate));
    }

    private List<ReportRow> getTimeAnalysisDetailRows(LocalDateTime fromDate, LocalDateTime toDate) throws SQLException {
        String sql = """
            SELECT 
                CASE 
                    WHEN EXTRACT(HOUR FROM transaction_time) BETWEEN 6 AND 11 THEN 'صبح'
                    WHEN EXTRACT(HOUR FROM transaction_time) BETWEEN 12 AND 17 THEN 'عصر'
                    WHEN EXTRACT(HOUR FROM transaction_time) BETWEEN 18 AND 23 THEN 'شب'
                    ELSE 'شب دیر'
                END as category,
                COUNT(*) as count,
                SUM(amount) as amount,
                ROUND(COUNT(*) * 100.0 / SUM(COUNT(*)) OVER(), 2) as percentage
            FROM transactions 
            WHERE transaction_time BETWEEN ? AND ?
            GROUP BY 
                CASE 
                    WHEN EXTRACT(HOUR FROM transaction_time) BETWEEN 6 AND 11 THEN 'صبح'
                    WHEN EXTRACT(HOUR FROM transaction_time) BETWEEN 12 AND 17 THEN 'عصر'
                    WHEN EXTRACT(HOUR FROM transaction_time) BETWEEN 18 AND 23 THEN 'شب'
                    ELSE 'شب دیر'
                END
            """;

        return databaseService.executeQuery(sql, rs -> {
            List<ReportRow> rows = new ArrayList<>();
            while (rs.next()) {
                rows.add(new ReportRow(
                        rs.getString("category"),
                        rs.getInt("count"),
                        rs.getBigDecimal("amount"),
                        rs.getDouble("percentage")
                ));
            }
            return rows;
        }, Timestamp.valueOf(fromDate), Timestamp.valueOf(toDate));
    }

    // Additional helper methods

    private int getProcessedTransactionCount(LocalDateTime fromDate, LocalDateTime toDate) throws SQLException {
        String sql = "SELECT COUNT(*) FROM transactions WHERE transaction_time BETWEEN ? AND ?";

        return databaseService.executeQuery(sql, rs -> {
            if (rs.next()) {
                return rs.getInt(1);
            }
            return 0;
        }, Timestamp.valueOf(fromDate), Timestamp.valueOf(toDate));
    }

    private double getAverageProcessingTime(LocalDateTime fromDate, LocalDateTime toDate) throws SQLException {
        String sql = """
            SELECT AVG(EXTRACT(EPOCH FROM (processed_time - transaction_time))) as avg_time
            FROM transactions 
            WHERE transaction_time BETWEEN ? AND ?
            AND processed_time IS NOT NULL
            """;

        return databaseService.executeQuery(sql, rs -> {
            if (rs.next()) {
                return rs.getDouble("avg_time") * 1000; // Convert to milliseconds
            }
            return 0.0;
        }, Timestamp.valueOf(fromDate), Timestamp.valueOf(toDate));
    }

    /**
     * Export report to PDF
     */
    public void exportToPdf(String reportType, LocalDateTime fromDate, LocalDateTime toDate, String filePath) throws Exception {
        ReportData data = generateReport(reportType, fromDate, toDate);

        // This would use a library like iText to generate PDF
        // For now, we'll just log the export
        logger.info("Exporting {} report to PDF: {}", reportType, filePath);
        logger.info("Report contains {} transactions", data.getTotalTransactions());
    }

    /**
     * Export report to Excel
     */
    public void exportToExcel(String reportType, LocalDateTime fromDate, LocalDateTime toDate, String filePath) throws Exception {
        ReportData data = generateReport(reportType, fromDate, toDate);

        // This would use Apache POI to generate Excel
        logger.info("Exporting {} report to Excel: {}", reportType, filePath);
        logger.info("Report contains {} detail rows", data.getDetailRows().size());
    }

    /**
     * Export report to CSV
     */
    public void exportToCsv(String reportType, LocalDateTime fromDate, LocalDateTime toDate, String filePath) throws Exception {
        ReportData data = generateReport(reportType, fromDate, toDate);

        // Simple CSV export implementation
        try (java.io.PrintWriter writer = new java.io.PrintWriter(new java.io.FileWriter(filePath))) {
            writer.println("Category,Count,Amount,Percentage");

            for (ReportRow row : data.getDetailRows()) {
                writer.printf("%s,%d,%.2f,%.2f%n",
                        row.category(),
                        row.count(),
                        row.amount().doubleValue(),
                        row.percentage()
                );
            }
        }

        logger.info("Exported {} report to CSV: {}", reportType, filePath);
    }

    // Data classes

    public static class ReportData {
        // Basic statistics
        private long totalTransactions;
        private long fraudDetected;
        private long suspiciousCount;
        private BigDecimal totalAmount = BigDecimal.ZERO;
        private BigDecimal avgTransactionAmount = BigDecimal.ZERO;
        private double fraudRate;
        private long uniqueCustomers;
        private double avgFraudScore;

        // Fraud-specific data
        private BigDecimal potentialFraudAmount = BigDecimal.ZERO;
        private BigDecimal avgFraudAmount = BigDecimal.ZERO;
        private long fraudCustomers;
        private long detectedFraud;
        private long falsePositives;
        private long falseNegatives;
        private double detectionRate;
        private double accuracyRate;

        // Performance data
        private double avgProcessingTime;
        private long analyzedTransactions;
        private double processingEfficiency;
        private double mlModelAccuracy;
        private String peakHour;
        private String commonPattern;
        private String topRiskFactor;

        // Chart data
        private Map<String, Integer> fraudTrendData = new HashMap<>();
        private Map<String, Integer> amountDistribution = new HashMap<>();
        private Map<String, Integer> riskLevelDistribution = new HashMap<>();
        private Map<String, Map<String, Integer>> transactionTypeData = new HashMap<>();
        private Map<String, Integer> timeAnalysisData = new HashMap<>();

        // Detail rows for table display
        private List<ReportRow> detailRows = new ArrayList<>();

        // Getters and setters
        public long getTotalTransactions() { return totalTransactions; }
        public void setTotalTransactions(long totalTransactions) { this.totalTransactions = totalTransactions; }

        public long getFraudDetected() { return fraudDetected; }
        public void setFraudDetected(long fraudDetected) { this.fraudDetected = fraudDetected; }

        public long getSuspiciousCount() { return suspiciousCount; }
        public void setSuspiciousCount(long suspiciousCount) { this.suspiciousCount = suspiciousCount; }

        public BigDecimal getTotalAmount() { return totalAmount; }
        public void setTotalAmount(BigDecimal totalAmount) { this.totalAmount = totalAmount; }

        public BigDecimal getAvgTransactionAmount() { return avgTransactionAmount; }
        public void setAvgTransactionAmount(BigDecimal avgTransactionAmount) { this.avgTransactionAmount = avgTransactionAmount; }

        public double getFraudRate() { return fraudRate; }
        public void setFraudRate(double fraudRate) { this.fraudRate = fraudRate; }

        public long getUniqueCustomers() { return uniqueCustomers; }
        public void setUniqueCustomers(long uniqueCustomers) { this.uniqueCustomers = uniqueCustomers; }

        public double getAvgFraudScore() { return avgFraudScore; }
        public void setAvgFraudScore(double avgFraudScore) { this.avgFraudScore = avgFraudScore; }

        public BigDecimal getPotentialFraudAmount() { return potentialFraudAmount; }
        public void setPotentialFraudAmount(BigDecimal potentialFraudAmount) { this.potentialFraudAmount = potentialFraudAmount; }

        public BigDecimal getAvgFraudAmount() { return avgFraudAmount; }
        public void setAvgFraudAmount(BigDecimal avgFraudAmount) { this.avgFraudAmount = avgFraudAmount; }

        public long getFraudCustomers() { return fraudCustomers; }
        public void setFraudCustomers(long fraudCustomers) { this.fraudCustomers = fraudCustomers; }

        public long getDetectedFraud() { return detectedFraud; }
        public void setDetectedFraud(long detectedFraud) { this.detectedFraud = detectedFraud; }

        public long getFalsePositives() { return falsePositives; }
        public void setFalsePositives(long falsePositives) { this.falsePositives = falsePositives; }

        public long getFalseNegatives() { return falseNegatives; }
        public void setFalseNegatives(long falseNegatives) { this.falseNegatives = falseNegatives; }

        public double getDetectionRate() { return detectionRate; }
        public void setDetectionRate(double detectionRate) { this.detectionRate = detectionRate; }

        public double getAccuracyRate() { return accuracyRate; }
        public void setAccuracyRate(double accuracyRate) { this.accuracyRate = accuracyRate; }

        public double getAvgProcessingTime() { return avgProcessingTime; }
        public void setAvgProcessingTime(double avgProcessingTime) { this.avgProcessingTime = avgProcessingTime; }

        public long getAnalyzedTransactions() { return analyzedTransactions; }
        public void setAnalyzedTransactions(long analyzedTransactions) { this.analyzedTransactions = analyzedTransactions; }

        public double getProcessingEfficiency() { return processingEfficiency; }
        public void setProcessingEfficiency(double processingEfficiency) { this.processingEfficiency = processingEfficiency; }

        public double getMlModelAccuracy() { return mlModelAccuracy; }
        public void setMlModelAccuracy(double mlModelAccuracy) { this.mlModelAccuracy = mlModelAccuracy; }

        public String getPeakHour() { return peakHour; }
        public void setPeakHour(String peakHour) { this.peakHour = peakHour; }

        public String getCommonPattern() { return commonPattern; }
        public void setCommonPattern(String commonPattern) { this.commonPattern = commonPattern; }

        public String getTopRiskFactor() { return topRiskFactor; }
        public void setTopRiskFactor(String topRiskFactor) { this.topRiskFactor = topRiskFactor; }

        public Map<String, Integer> getFraudTrendData() { return fraudTrendData; }
        public void setFraudTrendData(Map<String, Integer> fraudTrendData) { this.fraudTrendData = fraudTrendData; }

        public Map<String, Integer> getAmountDistribution() { return amountDistribution; }
        public void setAmountDistribution(Map<String, Integer> amountDistribution) { this.amountDistribution = amountDistribution; }

        public Map<String, Integer> getRiskLevelDistribution() { return riskLevelDistribution; }
        public void setRiskLevelDistribution(Map<String, Integer> riskLevelDistribution) { this.riskLevelDistribution = riskLevelDistribution; }

        public Map<String, Map<String, Integer>> getTransactionTypeData() { return transactionTypeData; }
        public void setTransactionTypeData(Map<String, Map<String, Integer>> transactionTypeData) { this.transactionTypeData = transactionTypeData; }

        public Map<String, Integer> getTimeAnalysisData() { return timeAnalysisData; }
        public void setTimeAnalysisData(Map<String, Integer> timeAnalysisData) { this.timeAnalysisData = timeAnalysisData; }

        public List<ReportRow> getDetailRows() { return detailRows; }
        public void setDetailRows(List<ReportRow> detailRows) { this.detailRows = detailRows; }
    }

    public record ReportRow(
            String category,
            int count,
            BigDecimal amount,
            double percentage
    ) {}
}
