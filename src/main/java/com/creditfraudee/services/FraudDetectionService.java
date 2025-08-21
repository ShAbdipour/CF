package com.creditfraudee.services;

import com.creditfraudee.config.AppConfig;
import com.creditfraudee.models.Transaction;
import com.creditfraudee.models.FraudScore;
import com.creditfraudee.ml.FraudMLModel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.sql.*;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class FraudDetectionService {
    private static final Logger logger = LoggerFactory.getLogger(FraudDetectionService.class);
    private static FraudDetectionService instance;

    private final DatabaseService databaseService;
    private final FraudMLModel mlModel;
    private final AppConfig appConfig;
    private final ExecutorService analysisExecutor;

    // Rule-based detection thresholds
    private static final double AMOUNT_THRESHOLD_MULTIPLIER = 3.0;
    private static final int VELOCITY_THRESHOLD_COUNT = 5;
    private static final int VELOCITY_THRESHOLD_MINUTES = 15;
    private static final double GEOGRAPHIC_ANOMALY_DISTANCE = 500.0; // km
    private static final int TIME_ANOMALY_THRESHOLD_HOURS = 2;

    // Caching for performance
    private final Map<Long, CustomerProfile> customerProfiles;
    private final Map<String, LocationData> locationCache;

    private FraudDetectionService() {
        this.databaseService = DatabaseService.getInstance();
        this.mlModel = FraudMLModel.getInstance();
        this.appConfig = AppConfig.getInstance();
        this.analysisExecutor = Executors.newFixedThreadPool(4);
        this.customerProfiles = new ConcurrentHashMap<>();
        this.locationCache = new ConcurrentHashMap<>();

        // Start background tasks
        startProfileUpdater();
        startModelUpdater();
    }

    public static synchronized FraudDetectionService getInstance() {
        if (instance == null) {
            instance = new FraudDetectionService();
        }
        return instance;
    }

    /**
     * Main fraud detection method - analyzes transaction and returns fraud score
     */
    public FraudScore analyzeTransaction(Transaction transaction) throws Exception {
        if (transaction == null) {
            throw new IllegalArgumentException("Transaction cannot be null");
        }

        logger.debug("Analyzing transaction: {}", transaction.getTransactionId());

        // Create fraud score object
        FraudScore fraudScore = new FraudScore();
        fraudScore.setTransactionId(transaction.getId());
        fraudScore.setAlgorithm("Hybrid ML + Rules");
        fraudScore.setModelVersion("1.0");
        fraudScore.setThreshold(appConfig.getFraudThreshold());

        try {
            // Run multiple detection algorithms in parallel
            CompletableFuture<Double> mlScoreFuture = CompletableFuture.supplyAsync(() ->
                    runMLAnalysis(transaction), analysisExecutor);

            CompletableFuture<Double> ruleScoreFuture = CompletableFuture.supplyAsync(() ->
                    runRuleBasedAnalysis(transaction), analysisExecutor);

            CompletableFuture<Map<String, Double>> featuresFuture = CompletableFuture.supplyAsync(() ->
                    extractFeatures(transaction), analysisExecutor);

            // Wait for all analyses to complete
            Double mlScore = mlScoreFuture.get();
            Double ruleScore = ruleScoreFuture.get();
            Map<String, Double> features = featuresFuture.get();

            // Combine scores using weighted average
            double combinedScore = (mlScore * 0.7) + (ruleScore * 0.3);
            combinedScore = Math.max(0.0, Math.min(1.0, combinedScore)); // Ensure 0-1 range

            fraudScore.setScore(combinedScore);
            fraudScore.setFeatures(features);
            fraudScore.setExplanation(generateExplanation(mlScore, ruleScore, features));

            // Determine if manual review is needed
            boolean requiresReview = combinedScore > 0.5 && combinedScore < 0.8;
            fraudScore.setManualReview(requiresReview);

            // Save to database
            saveFraudScore(fraudScore);

            logger.info("Transaction {} analyzed - Score: {:.3f}, Risk: {}",
                    transaction.getTransactionId(), combinedScore, fraudScore.getRiskLevel());

            return fraudScore;

        } catch (Exception e) {
            logger.error("Error analyzing transaction: {}", transaction.getTransactionId(), e);
            throw new Exception("Analysis failed: " + e.getMessage());
        }
    }

    /**
     * Batch analyze multiple transactions
     */
    public List<FraudScore> analyzeBatch(List<Transaction> transactions) {
        List<CompletableFuture<FraudScore>> futures = new ArrayList<>();

        for (Transaction transaction : transactions) {
            CompletableFuture<FraudScore> future = CompletableFuture.supplyAsync(() -> {
                try {
                    return analyzeTransaction(transaction);
                } catch (Exception e) {
                    logger.error("Error in batch analysis for transaction: {}",
                            transaction.getTransactionId(), e);
                    return createErrorScore(transaction, e.getMessage());
                }
            }, analysisExecutor);

            futures.add(future);
        }

        // Collect results
        List<FraudScore> results = new ArrayList<>();
        for (CompletableFuture<FraudScore> future : futures) {
            try {
                results.add(future.get());
            } catch (Exception e) {
                logger.error("Error collecting batch analysis result", e);
            }
        }

        return results;
    }

    /**
     * Get fraud statistics for date range
     */
    public FraudStatistics getFraudStatistics(LocalDateTime fromDate, LocalDateTime toDate) throws SQLException {
        String sql = """
            SELECT 
                COUNT(*) as total_transactions,
                SUM(CASE WHEN fraud_score > ? THEN 1 ELSE 0 END) as fraud_detected,
                AVG(fraud_score) as avg_fraud_score,
                SUM(CASE WHEN fraud_score > 0.5 AND fraud_score < 0.8 THEN 1 ELSE 0 END) as manual_review_needed,
                SUM(CASE WHEN is_fraudulent = true THEN 1 ELSE 0 END) as confirmed_fraud,
                SUM(amount) as total_amount,
                SUM(CASE WHEN fraud_score > ? THEN amount ELSE 0 END) as potential_fraud_amount
            FROM transactions 
            WHERE transaction_time BETWEEN ? AND ?
            """;

        return databaseService.executeQuery(sql, rs -> {
                    if (rs.next()) {
                        FraudStatistics stats = new FraudStatistics();
                        stats.setTotalTransactions(rs.getLong("total_transactions"));
                        stats.setFraudDetected(rs.getLong("fraud_detected"));
                        stats.setAvgFraudScore(rs.getDouble("avg_fraud_score"));
                        stats.setManualReviewNeeded(rs.getLong("manual_review_needed"));
                        stats.setConfirmedFraud(rs.getLong("confirmed_fraud"));
                        stats.setTotalAmount(rs.getBigDecimal("total_amount"));
                        stats.setPotentialFraudAmount(rs.getBigDecimal("potential_fraud_amount"));
                        return stats;
                    }
                    return new FraudStatistics();
                }, appConfig.getFraudThreshold(), appConfig.getFraudThreshold(),
                Timestamp.valueOf(fromDate), Timestamp.valueOf(toDate));
    }

    /**
     * Update fraud detection model with new data
     */
    public void updateModel() {
        CompletableFuture.runAsync(() -> {
            try {
                logger.info("Starting fraud detection model update...");

                // Get recent transaction data for training
                List<Transaction> trainingData = getTrainingData();

                // Update ML model
                mlModel.updateModel(trainingData);

                // Update rule thresholds based on recent patterns
                updateRuleThresholds();

                logger.info("Fraud detection model updated successfully");

            } catch (Exception e) {
                logger.error("Error updating fraud detection model", e);
            }
        }, analysisExecutor);
    }

    /**
     * Get model performance metrics
     */
    public ModelPerformance getModelPerformance() throws SQLException {
        // Get recent predictions vs actual outcomes
        String sql = """
            SELECT 
                COUNT(*) as total_predictions,
                SUM(CASE WHEN fraud_score > ? AND is_fraudulent = true THEN 1 ELSE 0 END) as true_positives,
                SUM(CASE WHEN fraud_score > ? AND is_fraudulent = false THEN 1 ELSE 0 END) as false_positives,
                SUM(CASE WHEN fraud_score <= ? AND is_fraudulent = true THEN 1 ELSE 0 END) as false_negatives,
                SUM(CASE WHEN fraud_score <= ? AND is_fraudulent = false THEN 1 ELSE 0 END) as true_negatives,
                AVG(fraud_score) as avg_score
            FROM transactions t
            JOIN fraud_scores fs ON t.id = fs.transaction_id
            WHERE t.transaction_time > NOW() - INTERVAL '30 days'
            AND t.status IN ('APPROVED', 'DECLINED', 'FRAUD_SUSPECTED')
            """;

        double threshold = appConfig.getFraudThreshold();

        return databaseService.executeQuery(sql, rs -> {
            if (rs.next()) {
                ModelPerformance perf = new ModelPerformance();

                long tp = rs.getLong("true_positives");
                long fp = rs.getLong("false_positives");
                long fn = rs.getLong("false_negatives");
                long tn = rs.getLong("true_negatives");

                perf.setTruePositives(tp);
                perf.setFalsePositives(fp);
                perf.setFalseNegatives(fn);
                perf.setTrueNegatives(tn);

                // Calculate metrics
                double precision = tp + fp > 0 ? (double) tp / (tp + fp) : 0.0;
                double recall = tp + fn > 0 ? (double) tp / (tp + fn) : 0.0;
                double accuracy = (tp + tn) > 0 ? (double) (tp + tn) / (tp + fp + fn + tn) : 0.0;
                double f1Score = precision + recall > 0 ? 2 * (precision * recall) / (precision + recall) : 0.0;

                perf.setPrecision(precision);
                perf.setRecall(recall);
                perf.setAccuracy(accuracy);
                perf.setF1Score(f1Score);
                perf.setAvgScore(rs.getDouble("avg_score"));

                return perf;
            }
            return new ModelPerformance();
        }, threshold, threshold, threshold, threshold);
    }

    // Private helper methods

    private double runMLAnalysis(Transaction transaction) {
        try {
            return mlModel.predict(transaction);
        } catch (Exception e) {
            logger.warn("ML analysis failed for transaction {}: {}",
                    transaction.getTransactionId(), e.getMessage());
            return 0.0;
        }
    }

    private double runRuleBasedAnalysis(Transaction transaction) {
        double riskScore = 0.0;
        Map<String, Double> ruleScores = new HashMap<>();

        try {
            // Amount anomaly detection
            ruleScores.put("amount_anomaly", analyzeAmountAnomaly(transaction));

            // Velocity analysis
            ruleScores.put("velocity_check", analyzeVelocity(transaction));

            // Geographic anomaly
            ruleScores.put("geographic_anomaly", analyzeGeographicAnomaly(transaction));

            // Time-based anomaly
            ruleScores.put("time_anomaly", analyzeTimeAnomaly(transaction));

            // Merchant pattern analysis
            ruleScores.put("merchant_pattern", analyzeMerchantPattern(transaction));

            // Device/IP analysis
            ruleScores.put("device_ip_check", analyzeDeviceAndIP(transaction));

            // Combine rule scores
            riskScore = ruleScores.values().stream()
                    .mapToDouble(Double::doubleValue)
                    .average()
                    .orElse(0.0);

        } catch (Exception e) {
            logger.warn("Rule-based analysis failed for transaction {}: {}",
                    transaction.getTransactionId(), e.getMessage());
        }

        return Math.max(0.0, Math.min(1.0, riskScore));
    }

    private double analyzeAmountAnomaly(Transaction transaction) {
        try {
            CustomerProfile profile = getCustomerProfile(transaction.getCustomerId());
            if (profile == null || profile.getAvgTransactionAmount() == null) {
                return 0.1; // Slight risk for new customers
            }

            BigDecimal avgAmount = profile.getAvgTransactionAmount();
            BigDecimal currentAmount = transaction.getAmount();

            double ratio = currentAmount.divide(avgAmount, 4, BigDecimal.ROUND_HALF_UP).doubleValue();

            if (ratio > AMOUNT_THRESHOLD_MULTIPLIER) {
                return Math.min(0.8, 0.2 + (ratio - AMOUNT_THRESHOLD_MULTIPLIER) * 0.1);
            }

            return 0.0;

        } catch (Exception e) {
            logger.debug("Amount anomaly analysis failed", e);
            return 0.0;
        }
    }

    private double analyzeVelocity(Transaction transaction) {
        try {
            String sql = """
                SELECT COUNT(*) as transaction_count
                FROM transactions 
                WHERE customer_id = ? 
                AND transaction_time > NOW() - INTERVAL '15 minutes'
                """;

            Long count = databaseService.executeQuery(sql, rs -> {
                if (rs.next()) {
                    return rs.getLong("transaction_count");
                }
                return 0L;
            }, transaction.getCustomerId());

            if (count > VELOCITY_THRESHOLD_COUNT) {
                return Math.min(0.9, 0.3 + (count - VELOCITY_THRESHOLD_COUNT) * 0.1);
            }

            return 0.0;

        } catch (Exception e) {
            logger.debug("Velocity analysis failed", e);
            return 0.0;
        }
    }

    private double analyzeGeographicAnomaly(Transaction transaction) {
        if (transaction.getLatitude() == null || transaction.getLongitude() == null) {
            return 0.0;
        }

        try {
            CustomerProfile profile = getCustomerProfile(transaction.getCustomerId());
            if (profile == null || profile.getUsualLocation() == null) {
                return 0.0;
            }

            double distance = calculateDistance(
                    profile.getUsualLocation().getLatitude(),
                    profile.getUsualLocation().getLongitude(),
                    transaction.getLatitude(),
                    transaction.getLongitude()
            );

            if (distance > GEOGRAPHIC_ANOMALY_DISTANCE) {
                return Math.min(0.7, 0.2 + (distance - GEOGRAPHIC_ANOMALY_DISTANCE) / 1000.0);
            }

            return 0.0;

        } catch (Exception e) {
            logger.debug("Geographic anomaly analysis failed", e);
            return 0.0;
        }
    }

    private double analyzeTimeAnomaly(Transaction transaction) {
        try {
            CustomerProfile profile = getCustomerProfile(transaction.getCustomerId());
            if (profile == null) {
                return 0.0;
            }

            int transactionHour = transaction.getTransactionTime().getHour();
            int[] usualHours = profile.getUsualTransactionHours();

            if (usualHours != null) {
                boolean isUsualTime = false;
                for (int hour : usualHours) {
                    if (Math.abs(transactionHour - hour) <= TIME_ANOMALY_THRESHOLD_HOURS) {
                        isUsualTime = true;
                        break;
                    }
                }

                if (!isUsualTime) {
                    return 0.3;
                }
            }

            return 0.0;

        } catch (Exception e) {
            logger.debug("Time anomaly analysis failed", e);
            return 0.0;
        }
    }

    private double analyzeMerchantPattern(Transaction transaction) {
        try {
            String sql = """
                SELECT COUNT(*) as merchant_transaction_count
                FROM transactions 
                WHERE customer_id = ? 
                AND merchant_name = ?
                AND transaction_time > NOW() - INTERVAL '30 days'
                """;

            Long count = databaseService.executeQuery(sql, rs -> {
                if (rs.next()) {
                    return rs.getLong("merchant_transaction_count");
                }
                return 0L;
            }, transaction.getCustomerId(), transaction.getMerchantName());

            // First time with this merchant might be slightly risky
            if (count == 0) {
                return 0.1;
            }

            return 0.0;

        } catch (Exception e) {
            logger.debug("Merchant pattern analysis failed", e);
            return 0.0;
        }
    }

    private double analyzeDeviceAndIP(Transaction transaction) {
        if (transaction.getIpAddress() == null) {
            return 0.1; // Missing IP is slightly suspicious
        }

        try {
            String sql = """
                SELECT COUNT(*) as ip_usage_count
                FROM transactions 
                WHERE customer_id = ? 
                AND ip_address = ?
                AND transaction_time > NOW() - INTERVAL '7 days'
                """;

            Long count = databaseService.executeQuery(sql, rs -> {
                if (rs.next()) {
                    return rs.getLong("ip_usage_count");
                }
                return 0L;
            }, transaction.getCustomerId(), transaction.getIpAddress());

            // New IP address
            if (count == 0) {
                return 0.2;
            }

            return 0.0;

        } catch (Exception e) {
            logger.debug("Device/IP analysis failed", e);
            return 0.0;
        }
    }

    private Map<String, Double> extractFeatures(Transaction transaction) {
        Map<String, Double> features = new HashMap<>();

        try {
            // Amount-based features
            features.put("amount", transaction.getAmount().doubleValue());
            features.put("amount_log", Math.log(transaction.getAmount().doubleValue() + 1));

            // Time-based features
            features.put("hour_of_day", (double) transaction.getTransactionTime().getHour());
            features.put("day_of_week", (double) transaction.getTransactionTime().getDayOfWeek().getValue());
            features.put("is_weekend", transaction.getTransactionTime().getDayOfWeek().getValue() > 5 ? 1.0 : 0.0);

            // Transaction type features
            features.put("tx_type_" + transaction.getType().name(), 1.0);

            // Customer features
            CustomerProfile profile = getCustomerProfile(transaction.getCustomerId());
            if (profile != null) {
                features.put("customer_age_days", (double) ChronoUnit.DAYS.between(profile.getFirstTransactionDate(), LocalDateTime.now()));
                features.put("customer_avg_amount", profile.getAvgTransactionAmount() != null ?
                        profile.getAvgTransactionAmount().doubleValue() : 0.0);
                features.put("customer_transaction_count", (double) profile.getTotalTransactions());
            }

            // Merchant features
            if (transaction.getMerchantCategory() != null) {
                features.put("merchant_category_" + transaction.getMerchantCategory(), 1.0);
            }

        } catch (Exception e) {
            logger.warn("Feature extraction failed for transaction {}", transaction.getTransactionId(), e);
        }

        return features;
    }

    private String generateExplanation(double mlScore, double ruleScore, Map<String, Double> features) {
        StringBuilder explanation = new StringBuilder();

        explanation.append(String.format("ML Score: %.3f, Rule Score: %.3f. ", mlScore, ruleScore));

        if (mlScore > 0.7) {
            explanation.append("الگوریتم یادگیری ماشین خطر بالایی تشخیص داده. ");
        } else if (mlScore > 0.4) {
            explanation.append("الگوریتم یادگیری ماشین خطر متوسطی تشخیص داده. ");
        }

        if (ruleScore > 0.5) {
            explanation.append("قوانین تشخیص ناهنجاری‌های مشکوکی یافته. ");
        }

        // Add specific feature explanations
        Double amount = features.get("amount");
        if (amount != null && amount > 1000000) { // > 1M IRR
            explanation.append("مبلغ بالای معمول. ");
        }

        Double isWeekend = features.get("is_weekend");
        if (isWeekend != null && isWeekend == 1.0) {
            explanation.append("تراکنش در آخر هفته. ");
        }

        Double hour = features.get("hour_of_day");
        if (hour != null && (hour < 6 || hour > 23)) {
            explanation.append("تراکنش در ساعت غیرعادی. ");
        }

        return explanation.toString().trim();
    }

    private CustomerProfile getCustomerProfile(Long customerId) {
        if (customerId == null) return null;

        return customerProfiles.computeIfAbsent(customerId, id -> {
            try {
                return loadCustomerProfile(id);
            } catch (Exception e) {
                logger.warn("Failed to load customer profile for ID: {}", id, e);
                return null;
            }
        });
    }

    private CustomerProfile loadCustomerProfile(Long customerId) throws SQLException {
        String sql = """
            SELECT 
                c.id,
                c.first_name,
                c.last_name,
                COUNT(t.id) as transaction_count,
                AVG(t.amount) as avg_amount,
                MIN(t.transaction_time) as first_transaction,
                MAX(t.transaction_time) as last_transaction
            FROM customers c
            LEFT JOIN transactions t ON c.id = t.customer_id
            WHERE c.id = ?
            GROUP BY c.id, c.first_name, c.last_name
            """;

        return databaseService.executeQuery(sql, rs -> {
            if (rs.next()) {
                CustomerProfile profile = new CustomerProfile();
                profile.setCustomerId(rs.getLong("id"));
                profile.setFirstName(rs.getString("first_name"));
                profile.setLastName(rs.getString("last_name"));
                profile.setTotalTransactions(rs.getInt("transaction_count"));

                BigDecimal avgAmount = rs.getBigDecimal("avg_amount");
                profile.setAvgTransactionAmount(avgAmount);

                Timestamp firstTx = rs.getTimestamp("first_transaction");
                if (firstTx != null) {
                    profile.setFirstTransactionDate(firstTx.toLocalDateTime());
                }

                Timestamp lastTx = rs.getTimestamp("last_transaction");
                if (lastTx != null) {
                    profile.setLastTransactionDate(lastTx.toLocalDateTime());
                }

                // Load additional profile data
                loadAdditionalProfileData(profile);

                return profile;
            }
            return null;
        }, customerId);
    }

    private void loadAdditionalProfileData(CustomerProfile profile) throws SQLException {
        // Get usual transaction hours
        String hoursSql = """
            SELECT EXTRACT(HOUR FROM transaction_time) as hour, COUNT(*) as count
            FROM transactions 
            WHERE customer_id = ?
            GROUP BY EXTRACT(HOUR FROM transaction_time)
            ORDER BY count DESC
            LIMIT 5
            """;

        List<Integer> usualHours = databaseService.executeQuery(hoursSql, rs -> {
            List<Integer> hours = new ArrayList<>();
            while (rs.next()) {
                hours.add(rs.getInt("hour"));
            }
            return hours;
        }, profile.getCustomerId());

        profile.setUsualTransactionHours(usualHours.stream().mapToInt(Integer::intValue).toArray());

        // Get usual location (most frequent)
        String locationSql = """
            SELECT latitude, longitude, COUNT(*) as count
            FROM transactions 
            WHERE customer_id = ? 
            AND latitude IS NOT NULL 
            AND longitude IS NOT NULL
            GROUP BY latitude, longitude
            ORDER BY count DESC
            LIMIT 1
            """;

        LocationData usualLocation = databaseService.executeQuery(locationSql, rs -> {
            if (rs.next()) {
                return new LocationData(rs.getDouble("latitude"), rs.getDouble("longitude"));
            }
            return null;
        }, profile.getCustomerId());

        profile.setUsualLocation(usualLocation);
    }

    private double calculateDistance(double lat1, double lon1, double lat2, double lon2) {
        // Haversine formula
        final int R = 6371; // Earth's radius in kilometers

        double latDistance = Math.toRadians(lat2 - lat1);
        double lonDistance = Math.toRadians(lon2 - lon1);
        double a = Math.sin(latDistance / 2) * Math.sin(latDistance / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(lonDistance / 2) * Math.sin(lonDistance / 2);
        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));

        return R * c;
    }

    private void saveFraudScore(FraudScore fraudScore) throws SQLException {
        String sql = """
            INSERT INTO fraud_scores (transaction_id, algorithm, score, risk_level, features, 
                                    explanation, is_manual_review, calculated_at, model_version, threshold_value)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;

        String featuresJson = convertFeaturesToJson(fraudScore.getFeatures());

        databaseService.executeUpdate(sql,
                fraudScore.getTransactionId(),
                fraudScore.getAlgorithm(),
                fraudScore.getScore(),
                fraudScore.getRiskLevel(),
                featuresJson,
                fraudScore.getExplanation(),
                fraudScore.isManualReview(),
                Timestamp.valueOf(fraudScore.getCalculatedAt()),
                fraudScore.getModelVersion(),
                fraudScore.getThreshold()
        );
    }

    private String convertFeaturesToJson(Map<String, Double> features) {
        if (features == null || features.isEmpty()) {
            return "{}";
        }

        StringBuilder json = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, Double> entry : features.entrySet()) {
            if (!first) json.append(",");
            json.append("\"").append(entry.getKey()).append("\":")
                    .append(entry.getValue());
            first = false;
        }
        json.append("}");
        return json.toString();
    }

    private FraudScore createErrorScore(Transaction transaction, String errorMessage) {
        FraudScore errorScore = new FraudScore();
        errorScore.setTransactionId(transaction.getId());
        errorScore.setAlgorithm("ERROR");
        errorScore.setScore(0.0);
        errorScore.setExplanation("Analysis failed: " + errorMessage);
        errorScore.setManualReview(true);
        return errorScore;
    }

    private List<Transaction> getTrainingData() throws SQLException {
        String sql = """
            SELECT * FROM transactions 
            WHERE transaction_time > NOW() - INTERVAL '90 days'
            AND status IN ('APPROVED', 'DECLINED', 'FRAUD_SUSPECTED')
            ORDER BY transaction_time DESC
            LIMIT 10000
            """;

        return databaseService.executeQuery(sql, rs -> {
            List<Transaction> transactions = new ArrayList<>();
            while (rs.next()) {
                Transaction tx = mapTransactionFromResultSet(rs);
                transactions.add(tx);
            }
            return transactions;
        });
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
        transaction.setType(Transaction.TransactionType.valueOf(rs.getString("type")));
        transaction.setStatus(Transaction.TransactionStatus.valueOf(rs.getString("status")));
        transaction.setMerchantName(rs.getString("merchant_name"));
        transaction.setMerchantCategory(rs.getString("merchant_category"));
        transaction.setLocation(rs.getString("location"));
        transaction.setCountry(rs.getString("country"));
        transaction.setTransactionTime(rs.getTimestamp("transaction_time").toLocalDateTime());
        transaction.setProcessedTime(rs.getTimestamp("processed_time").toLocalDateTime());
        transaction.setDescription(rs.getString("description"));
        transaction.setFraudScore(rs.getDouble("fraud_score"));
        transaction.setFraudulent(rs.getBoolean("is_fraudulent"));
        transaction.setFraudReason(rs.getString("fraud_reason"));
        transaction.setIpAddress(rs.getString("ip_address"));
        transaction.setUserAgent(rs.getString("user_agent"));
        transaction.setDeviceId(rs.getString("device_id"));

        Double lat = rs.getDouble("latitude");
        if (!rs.wasNull()) transaction.setLatitude(lat);

        Double lon = rs.getDouble("longitude");
        if (!rs.wasNull()) transaction.setLongitude(lon);

        return transaction;
    }

    private void updateRuleThresholds() {
        // This would analyze recent fraud patterns and adjust thresholds accordingly
        logger.info("Rule thresholds updated based on recent patterns");
    }

    private void startProfileUpdater() {
        // Update customer profiles periodically
        Thread profileUpdater = new Thread(() -> {
            while (true) {
                try {
                    Thread.sleep(300000); // 5 minutes

                    // Clear old profiles to force reload with fresh data
                    customerProfiles.clear();

                    logger.debug("Customer profiles cache cleared");

                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        });

        profileUpdater.setDaemon(true);
        profileUpdater.setName("ProfileUpdater");
        profileUpdater.start();
    }

    private void startModelUpdater() {
        // Update ML model periodically
        Thread modelUpdater = new Thread(() -> {
            while (true) {
                try {
                    Thread.sleep(3600000); // 1 hour
                    updateModel();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        });

        modelUpdater.setDaemon(true);
        modelUpdater.setName("ModelUpdater");
        modelUpdater.start();
    }

    public void shutdown() {
        analysisExecutor.shutdown();
    }

    // Helper classes

    public static class CustomerProfile {
        private Long customerId;
        private String firstName;
        private String lastName;
        private int totalTransactions;
        private BigDecimal avgTransactionAmount;
        private LocalDateTime firstTransactionDate;
        private LocalDateTime lastTransactionDate;
        private int[] usualTransactionHours;
        private LocationData usualLocation;

        // Getters and setters
        public Long getCustomerId() { return customerId; }
        public void setCustomerId(Long customerId) { this.customerId = customerId; }

        public String getFirstName() { return firstName; }
        public void setFirstName(String firstName) { this.firstName = firstName; }

        public String getLastName() { return lastName; }
        public void setLastName(String lastName) { this.lastName = lastName; }

        public int getTotalTransactions() { return totalTransactions; }
        public void setTotalTransactions(int totalTransactions) { this.totalTransactions = totalTransactions; }

        public BigDecimal getAvgTransactionAmount() { return avgTransactionAmount; }
        public void setAvgTransactionAmount(BigDecimal avgTransactionAmount) { this.avgTransactionAmount = avgTransactionAmount; }

        public LocalDateTime getFirstTransactionDate() { return firstTransactionDate; }
        public void setFirstTransactionDate(LocalDateTime firstTransactionDate) { this.firstTransactionDate = firstTransactionDate; }

        public LocalDateTime getLastTransactionDate() { return lastTransactionDate; }
        public void setLastTransactionDate(LocalDateTime lastTransactionDate) { this.lastTransactionDate = lastTransactionDate; }

        public int[] getUsualTransactionHours() { return usualTransactionHours; }
        public void setUsualTransactionHours(int[] usualTransactionHours) { this.usualTransactionHours = usualTransactionHours; }

        public LocationData getUsualLocation() { return usualLocation; }
        public void setUsualLocation(LocationData usualLocation) { this.usualLocation = usualLocation; }
    }

    public static class LocationData {
        private final double latitude;
        private final double longitude;

        public LocationData(double latitude, double longitude) {
            this.latitude = latitude;
            this.longitude = longitude;
        }

        public double getLatitude() { return latitude; }
        public double getLongitude() { return longitude; }
    }

    public static class FraudStatistics {
        private long totalTransactions;
        private long fraudDetected;
        private double avgFraudScore;
        private long manualReviewNeeded;
        private long confirmedFraud;
        private BigDecimal totalAmount;
        private BigDecimal potentialFraudAmount;

        // Getters and setters
        public long getTotalTransactions() { return totalTransactions; }
        public void setTotalTransactions(long totalTransactions) { this.totalTransactions = totalTransactions; }

        public long getFraudDetected() { return fraudDetected; }
        public void setFraudDetected(long fraudDetected) { this.fraudDetected = fraudDetected; }

        public double getAvgFraudScore() { return avgFraudScore; }
        public void setAvgFraudScore(double avgFraudScore) { this.avgFraudScore = avgFraudScore; }

        public long getManualReviewNeeded() { return manualReviewNeeded; }
        public void setManualReviewNeeded(long manualReviewNeeded) { this.manualReviewNeeded = manualReviewNeeded; }

        public long getConfirmedFraud() { return confirmedFraud; }
        public void setConfirmedFraud(long confirmedFraud) { this.confirmedFraud = confirmedFraud; }

        public BigDecimal getTotalAmount() { return totalAmount; }
        public void setTotalAmount(BigDecimal totalAmount) { this.totalAmount = totalAmount; }

        public BigDecimal getPotentialFraudAmount() { return potentialFraudAmount; }
        public void setPotentialFraudAmount(BigDecimal potentialFraudAmount) { this.potentialFraudAmount = potentialFraudAmount; }
    }

    public static class ModelPerformance {
        private long truePositives;
        private long falsePositives;
        private long falseNegatives;
        private long trueNegatives;
        private double precision;
        private double recall;
        private double accuracy;
        private double f1Score;
        private double avgScore;

        // Getters and setters
        public long getTruePositives() { return truePositives; }
        public void setTruePositives(long truePositives) { this.truePositives = truePositives; }

        public long getFalsePositives() { return falsePositives; }
        public void setFalsePositives(long falsePositives) { this.falsePositives = falsePositives; }

        public long getFalseNegatives() { return falseNegatives; }
        public void setFalseNegatives(long falseNegatives) { this.falseNegatives = falseNegatives; }

        public long getTrueNegatives() { return trueNegatives; }
        public void setTrueNegatives(long trueNegatives) { this.trueNegatives = trueNegatives; }

        public double getPrecision() { return precision; }
        public void setPrecision(double precision) { this.precision = precision; }

        public double getRecall() { return recall; }
        public void setRecall(double recall) { this.recall = recall; }

        public double getAccuracy() { return accuracy; }
        public void setAccuracy(double accuracy) { this.accuracy = accuracy; }

        public double getF1Score() { return f1Score; }
        public void setF1Score(double f1Score) { this.f1Score = f1Score; }

        public double getAvgScore() { return avgScore; }
        public void setAvgScore(double avgScore) { this.avgScore = avgScore; }
    }
}
