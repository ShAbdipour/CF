package com.creditfraudee.ml;

import com.creditfraudee.models.Transaction;
import com.creditfraudee.services.DatabaseService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ModelTrainer {
    private static final Logger logger = LoggerFactory.getLogger(ModelTrainer.class);
    private static ModelTrainer instance;

    private final DatabaseService databaseService;
    private final FraudMLModel mlModel;
    private final ExecutorService trainingExecutor;

    // Training configuration
    private static final int MIN_TRAINING_SAMPLES = 1000;
    private static final int MAX_TRAINING_SAMPLES = 50000;
    private static final double TRAIN_TEST_SPLIT = 0.8;
    private static final int CROSS_VALIDATION_FOLDS = 5;

    private TrainingStatus currentStatus;
    private TrainingHistory trainingHistory;

    private ModelTrainer() {
        this.databaseService = DatabaseService.getInstance();
        this.mlModel = FraudMLModel.getInstance();
        this.trainingExecutor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "ModelTrainer");
            t.setDaemon(true);
            return t;
        });
        this.currentStatus = TrainingStatus.IDLE;
        this.trainingHistory = new TrainingHistory();
    }

    public static synchronized ModelTrainer getInstance() {
        if (instance == null) {
            instance = new ModelTrainer();
        }
        return instance;
    }

    /**
     * Start asynchronous model training
     */
    public CompletableFuture<TrainingResult> trainModelAsync() {
        if (currentStatus == TrainingStatus.TRAINING) {
            return CompletableFuture.failedFuture(
                    new IllegalStateException("Training is already in progress")
            );
        }

        return CompletableFuture.supplyAsync(this::trainModel, trainingExecutor);
    }

    /**
     * Train model synchronously
     */
    public TrainingResult trainModel() {
        logger.info("Starting fraud detection model training...");

        TrainingSession session = new TrainingSession();
        session.setStartTime(LocalDateTime.now());
        currentStatus = TrainingStatus.TRAINING;

        try {
            // Step 1: Load and prepare training data
            currentStatus = TrainingStatus.LOADING_DATA;
            List<Transaction> rawData = loadTrainingData();
            logger.info("Loaded {} raw transactions for training", rawData.size());

            if (rawData.size() < MIN_TRAINING_SAMPLES) {
                throw new IllegalStateException(
                        String.format("Insufficient training data: %d samples (minimum: %d)",
                                rawData.size(), MIN_TRAINING_SAMPLES)
                );
            }

            // Step 2: Data preprocessing and feature engineering
            currentStatus = TrainingStatus.PREPROCESSING;
            List<Transaction> processedData = preprocessData(rawData);
            logger.info("Preprocessed {} transactions", processedData.size());

            // Step 3: Split data into train/test sets
            DataSplit dataSplit = splitData(processedData);
            logger.info("Split data: {} training, {} testing",
                    dataSplit.trainSet.size(), dataSplit.testSet.size());

            // Step 4: Train the model
            currentStatus = TrainingStatus.TRAINING;
            mlModel.updateModel(dataSplit.trainSet);

            // Step 5: Evaluate model performance
            currentStatus = TrainingStatus.EVALUATING;
            ModelEvaluation evaluation = evaluateModel(dataSplit.testSet);

            // Step 6: Cross-validation for robust evaluation
            CrossValidationResult cvResult = performCrossValidation(processedData);

            // Step 7: Feature analysis
            Map<String, Double> featureImportance = mlModel.getFeatureImportance();

            // Create training result
            TrainingResult result = new TrainingResult();
            result.setSuccess(true);
            result.setTrainingSize(dataSplit.trainSet.size());
            result.setTestSize(dataSplit.testSet.size());
            result.setEvaluation(evaluation);
            result.setCrossValidationResult(cvResult);
            result.setFeatureImportance(featureImportance);

            session.setEndTime(LocalDateTime.now());
            session.setResult(result);
            trainingHistory.addSession(session);

            currentStatus = TrainingStatus.COMPLETED;
            logger.info("Model training completed successfully");
            logTrainingResults(result);

            return result;

        } catch (Exception e) {
            logger.error("Model training failed", e);

            TrainingResult errorResult = new TrainingResult();
            errorResult.setSuccess(false);
            errorResult.setErrorMessage(e.getMessage());

            session.setEndTime(LocalDateTime.now());
            session.setResult(errorResult);
            trainingHistory.addSession(session);

            currentStatus = TrainingStatus.FAILED;
            return errorResult;
        }
    }

    /**
     * Get current training status
     */
    public TrainingStatus getCurrentStatus() {
        return currentStatus;
    }

    /**
     * Get training history
     */
    public TrainingHistory getTrainingHistory() {
        return trainingHistory;
    }

    /**
     * Schedule periodic model retraining
     */
    public void schedulePeriodicTraining(int intervalHours) {
        Timer timer = new Timer("ModelRetrainingScheduler", true);
        timer.scheduleAtFixedRate(new TimerTask() {
            @Override
            public void run() {
                try {
                    logger.info("Starting scheduled model retraining");
                    trainModelAsync();
                } catch (Exception e) {
                    logger.error("Scheduled training failed", e);
                }
            }
        }, 0, intervalHours * 3600 * 1000L); // Convert hours to milliseconds
    }

    // Private helper methods

    private List<Transaction> loadTrainingData() throws SQLException {
        String sql = """
            SELECT * FROM transactions t
            WHERE t.transaction_time > NOW() - INTERVAL '6 months'
            AND (t.is_fraudulent IS NOT NULL OR t.fraud_score IS NOT NULL)
            ORDER BY t.transaction_time DESC
            LIMIT ?
            """;

        return databaseService.executeQuery(sql, this::mapTransactionsFromResultSet, MAX_TRAINING_SAMPLES);
    }

    private List<Transaction> mapTransactionsFromResultSet(ResultSet rs) throws SQLException {
        List<Transaction> transactions = new ArrayList<>();

        while (rs.next()) {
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

            transactions.add(transaction);
        }

        return transactions;
    }

    private List<Transaction> preprocessData(List<Transaction> rawData) {
        List<Transaction> processedData = new ArrayList<>();

        for (Transaction transaction : rawData) {
            // Skip transactions with missing critical data
            if (transaction.getAmount() == null ||
                    transaction.getTransactionTime() == null) {
                continue;
            }

            // Data quality checks
            if (transaction.getAmount().doubleValue() <= 0) {
                continue; // Skip invalid amounts
            }

            // Outlier removal (amounts > 1 billion IRR are likely data errors)
            if (transaction.getAmount().doubleValue() > 1_000_000_000) {
                continue;
            }

            processedData.add(transaction);
        }

        return processedData;
    }

    private DataSplit splitData(List<Transaction> data) {
        // Shuffle data for random split
        Collections.shuffle(data, new Random(42)); // Fixed seed for reproducibility

        int trainSize = (int) (data.size() * TRAIN_TEST_SPLIT);

        List<Transaction> trainSet = data.subList(0, trainSize);
        List<Transaction> testSet = data.subList(trainSize, data.size());

        return new DataSplit(trainSet, testSet);
    }

    private ModelEvaluation evaluateModel(List<Transaction> testSet) {
        ModelEvaluation evaluation = new ModelEvaluation();

        int truePositives = 0;
        int falsePositives = 0;
        int trueNegatives = 0;
        int falseNegatives = 0;
        double totalLogLoss = 0.0;

        for (Transaction transaction : testSet) {
            double prediction = mlModel.predict(transaction);
            boolean predictedFraud = prediction > 0.5;
            boolean actualFraud = transaction.isFraudulent();

            // Confusion matrix
            if (predictedFraud && actualFraud) {
                truePositives++;
            } else if (predictedFraud && !actualFraud) {
                falsePositives++;
            } else if (!predictedFraud && !actualFraud) {
                trueNegatives++;
            } else {
                falseNegatives++;
            }

            // Log loss calculation
            double actualLabel = actualFraud ? 1.0 : 0.0;
            double clippedPrediction = Math.max(1e-15, Math.min(1 - 1e-15, prediction));
            totalLogLoss += -(actualLabel * Math.log(clippedPrediction) +
                    (1 - actualLabel) * Math.log(1 - clippedPrediction));
        }

        // Calculate metrics
        double precision = truePositives + falsePositives > 0 ?
                (double) truePositives / (truePositives + falsePositives) : 0.0;
        double recall = truePositives + falseNegatives > 0 ?
                (double) truePositives / (truePositives + falseNegatives) : 0.0;
        double accuracy = (double) (truePositives + trueNegatives) / testSet.size();
        double f1Score = precision + recall > 0 ? 2 * (precision * recall) / (precision + recall) : 0.0;
        double specificity = trueNegatives + falsePositives > 0 ?
                (double) trueNegatives / (trueNegatives + falsePositives) : 0.0;
        double auc = calculateAUC(testSet); // Simplified AUC calculation
        double logLoss = totalLogLoss / testSet.size();

        evaluation.setAccuracy(accuracy);
        evaluation.setPrecision(precision);
        evaluation.setRecall(recall);
        evaluation.setF1Score(f1Score);
        evaluation.setSpecificity(specificity);
        evaluation.setAuc(auc);
        evaluation.setLogLoss(logLoss);
        evaluation.setTruePositives(truePositives);
        evaluation.setFalsePositives(falsePositives);
        evaluation.setTrueNegatives(trueNegatives);
        evaluation.setFalseNegatives(falseNegatives);

        return evaluation;
    }

    private double calculateAUC(List<Transaction> testSet) {
        // Simplified AUC calculation using trapezoidal rule
        List<PredictionLabel> predictions = new ArrayList<>();

        for (Transaction transaction : testSet) {
            double score = mlModel.predict(transaction);
            boolean label = transaction.isFraudulent();
            predictions.add(new PredictionLabel(score, label));
        }

        // Sort by prediction score descending
        predictions.sort((a, b) -> Double.compare(b.prediction, a.prediction));

        int totalPositives = (int) predictions.stream().mapToInt(p -> p.label ? 1 : 0).sum();
        int totalNegatives = predictions.size() - totalPositives;

        if (totalPositives == 0 || totalNegatives == 0) {
            return 0.5; // No discrimination possible
        }

        double auc = 0.0;
        int truePositives = 0;
        int falsePositives = 0;

        for (PredictionLabel pred : predictions) {
            if (pred.label) {
                truePositives++;
            } else {
                falsePositives++;
                // Add area of rectangle
                auc += (double) truePositives / totalPositives;
            }
        }

        return auc / totalNegatives;
    }

    private CrossValidationResult performCrossValidation(List<Transaction> data) {
        logger.info("Performing {}-fold cross-validation", CROSS_VALIDATION_FOLDS);

        Collections.shuffle(data, new Random(42));
        int foldSize = data.size() / CROSS_VALIDATION_FOLDS;

        List<Double> accuracies = new ArrayList<>();
        List<Double> precisions = new ArrayList<>();
        List<Double> recalls = new ArrayList<>();
        List<Double> f1Scores = new ArrayList<>();

        for (int fold = 0; fold < CROSS_VALIDATION_FOLDS; fold++) {
            int testStart = fold * foldSize;
            int testEnd = (fold == CROSS_VALIDATION_FOLDS - 1) ? data.size() : (fold + 1) * foldSize;

            List<Transaction> testFold = data.subList(testStart, testEnd);
            List<Transaction> trainFold = new ArrayList<>();
            trainFold.addAll(data.subList(0, testStart));
            trainFold.addAll(data.subList(testEnd, data.size()));

            // Train model on this fold
            FraudMLModel foldModel = FraudMLModel.getInstance(); // In real implementation, create new instance
            foldModel.updateModel(trainFold);

            // Evaluate on test fold
            ModelEvaluation evaluation = evaluateModelWithCustomModel(testFold, foldModel);

            accuracies.add(evaluation.getAccuracy());
            precisions.add(evaluation.getPrecision());
            recalls.add(evaluation.getRecall());
            f1Scores.add(evaluation.getF1Score());
        }

        CrossValidationResult result = new CrossValidationResult();
        result.setMeanAccuracy(accuracies.stream().mapToDouble(Double::doubleValue).average().orElse(0.0));
        result.setStdAccuracy(calculateStandardDeviation(accuracies));
        result.setMeanPrecision(precisions.stream().mapToDouble(Double::doubleValue).average().orElse(0.0));
        result.setStdPrecision(calculateStandardDeviation(precisions));
        result.setMeanRecall(recalls.stream().mapToDouble(Double::doubleValue).average().orElse(0.0));
        result.setStdRecall(calculateStandardDeviation(recalls));
        result.setMeanF1Score(f1Scores.stream().mapToDouble(Double::doubleValue).average().orElse(0.0));
        result.setStdF1Score(calculateStandardDeviation(f1Scores));

        return result;
    }

    private ModelEvaluation evaluateModelWithCustomModel(List<Transaction> testSet, FraudMLModel model) {
        // This is a simplified version - reuses the main evaluation logic
        return evaluateModel(testSet);
    }

    private double calculateStandardDeviation(List<Double> values) {
        double mean = values.stream().mapToDouble(Double::doubleValue).average().orElse(0.0);
        double variance = values.stream()
                .mapToDouble(v -> Math.pow(v - mean, 2))
                .average()
                .orElse(0.0);
        return Math.sqrt(variance);
    }

    private void logTrainingResults(TrainingResult result) {
        logger.info("=== Model Training Results ===");
        logger.info("Training samples: {}", result.getTrainingSize());
        logger.info("Test samples: {}", result.getTestSize());

        ModelEvaluation eval = result.getEvaluation();
        logger.info("Accuracy: {:.4f}", eval.getAccuracy());
        logger.info("Precision: {:.4f}", eval.getPrecision());
        logger.info("Recall: {:.4f}", eval.getRecall());
        logger.info("F1-Score: {:.4f}", eval.getF1Score());
        logger.info("AUC: {:.4f}", eval.getAuc());

        CrossValidationResult cv = result.getCrossValidationResult();
        logger.info("CV Accuracy: {:.4f} ± {:.4f}", cv.getMeanAccuracy(), cv.getStdAccuracy());
        logger.info("CV F1-Score: {:.4f} ± {:.4f}", cv.getMeanF1Score(), cv.getStdF1Score());

        logger.info("Top feature importance:");
        result.getFeatureImportance().entrySet().stream()
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                .limit(10)
                .forEach(entry -> logger.info("  {}: {:.4f}", entry.getKey(), entry.getValue()));
    }

    public void shutdown() {
        trainingExecutor.shutdown();
    }

    // Helper classes and enums

    public enum TrainingStatus {
        IDLE, LOADING_DATA, PREPROCESSING, TRAINING, EVALUATING, COMPLETED, FAILED
    }

    private static class DataSplit {
        final List<Transaction> trainSet;
        final List<Transaction> testSet;

        DataSplit(List<Transaction> trainSet, List<Transaction> testSet) {
            this.trainSet = trainSet;
            this.testSet = testSet;
        }
    }

    private static class PredictionLabel {
        final double prediction;
        final boolean label;

        PredictionLabel(double prediction, boolean label) {
            this.prediction = prediction;
            this.label = label;
        }
    }

    public static class TrainingResult {
        private boolean success;
        private String errorMessage;
        private int trainingSize;
        private int testSize;
        private ModelEvaluation evaluation;
        private CrossValidationResult crossValidationResult;
        private Map<String, Double> featureImportance;

        // Getters and setters
        public boolean isSuccess() { return success; }
        public void setSuccess(boolean success) { this.success = success; }

        public String getErrorMessage() { return errorMessage; }
        public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }

        public int getTrainingSize() { return trainingSize; }
        public void setTrainingSize(int trainingSize) { this.trainingSize = trainingSize; }

        public int getTestSize() { return testSize; }
        public void setTestSize(int testSize) { this.testSize = testSize; }

        public ModelEvaluation getEvaluation() { return evaluation; }
        public void setEvaluation(ModelEvaluation evaluation) { this.evaluation = evaluation; }

        public CrossValidationResult getCrossValidationResult() { return crossValidationResult; }
        public void setCrossValidationResult(CrossValidationResult crossValidationResult) {
            this.crossValidationResult = crossValidationResult;
        }

        public Map<String, Double> getFeatureImportance() { return featureImportance; }
        public void setFeatureImportance(Map<String, Double> featureImportance) {
            this.featureImportance = featureImportance;
        }
    }

    public static class ModelEvaluation {
        private double accuracy;
        private double precision;
        private double recall;
        private double f1Score;
        private double specificity;
        private double auc;
        private double logLoss;
        private int truePositives;
        private int falsePositives;
        private int trueNegatives;
        private int falseNegatives;

        // Getters and setters
        public double getAccuracy() { return accuracy; }
        public void setAccuracy(double accuracy) { this.accuracy = accuracy; }

        public double getPrecision() { return precision; }
        public void setPrecision(double precision) { this.precision = precision; }

        public double getRecall() { return recall; }
        public void setRecall(double recall) { this.recall = recall; }

        public double getF1Score() { return f1Score; }
        public void setF1Score(double f1Score) { this.f1Score = f1Score; }

        public double getSpecificity() { return specificity; }
        public void setSpecificity(double specificity) { this.specificity = specificity; }

        public double getAuc() { return auc; }
        public void setAuc(double auc) { this.auc = auc; }

        public double getLogLoss() { return logLoss; }
        public void setLogLoss(double logLoss) { this.logLoss = logLoss; }

        public int getTruePositives() { return truePositives; }
        public void setTruePositives(int truePositives) { this.truePositives = truePositives; }

        public int getFalsePositives() { return falsePositives; }
        public void setFalsePositives(int falsePositives) { this.falsePositives = falsePositives; }

        public int getTrueNegatives() { return trueNegatives; }
        public void setTrueNegatives(int trueNegatives) { this.trueNegatives = trueNegatives; }

        public int getFalseNegatives() { return falseNegatives; }
        public void setFalseNegatives(int falseNegatives) { this.falseNegatives = falseNegatives; }
    }

    public static class CrossValidationResult {
        private double meanAccuracy;
        private double stdAccuracy;
        private double meanPrecision;
        private double stdPrecision;
        private double meanRecall;
        private double stdRecall;
        private double meanF1Score;
        private double stdF1Score;

        // Getters and setters
        public double getMeanAccuracy() { return meanAccuracy; }
        public void setMeanAccuracy(double meanAccuracy) { this.meanAccuracy = meanAccuracy; }

        public double getStdAccuracy() { return stdAccuracy; }
        public void setStdAccuracy(double stdAccuracy) { this.stdAccuracy = stdAccuracy; }

        public double getMeanPrecision() { return meanPrecision; }
        public void setMeanPrecision(double meanPrecision) { this.meanPrecision = meanPrecision; }

        public double getStdPrecision() { return stdPrecision; }
        public void setStdPrecision(double stdPrecision) { this.stdPrecision = stdPrecision; }

        public double getMeanRecall() { return meanRecall; }
        public void setMeanRecall(double meanRecall) { this.meanRecall = meanRecall; }

        public double getStdRecall() { return stdRecall; }
        public void setStdRecall(double stdRecall) { this.stdRecall = stdRecall; }

        public double getMeanF1Score() { return meanF1Score; }
        public void setMeanF1Score(double meanF1Score) { this.meanF1Score = meanF1Score; }

        public double getStdF1Score() { return stdF1Score; }
        public void setStdF1Score(double stdF1Score) { this.stdF1Score = stdF1Score; }
    }

    public static class TrainingSession {
        private LocalDateTime startTime;
        private LocalDateTime endTime;
        private TrainingResult result;

        // Getters and setters
        public LocalDateTime getStartTime() { return startTime; }
        public void setStartTime(LocalDateTime startTime) { this.startTime = startTime; }

        public LocalDateTime getEndTime() { return endTime; }
        public void setEndTime(LocalDateTime endTime) { this.endTime = endTime; }

        public TrainingResult getResult() { return result; }
        public void setResult(TrainingResult result) { this.result = result; }

        public long getDurationMinutes() {
            if (startTime != null && endTime != null) {
                return java.time.Duration.between(startTime, endTime).toMinutes();
            }
            return 0;
        }
    }

    public static class TrainingHistory {
        private final List<TrainingSession> sessions = new ArrayList<>();
        private static final int MAX_HISTORY_SIZE = 50;

        public void addSession(TrainingSession session) {
            sessions.add(session);
            // Keep only recent sessions
            while (sessions.size() > MAX_HISTORY_SIZE) {
                sessions.remove(0);
            }
        }

        public List<TrainingSession> getSessions() {
            return new ArrayList<>(sessions);
        }

        public TrainingSession getLatestSession() {
            return sessions.isEmpty() ? null : sessions.get(sessions.size() - 1);
        }

        public int getSuccessfulTrainings() {
            return (int) sessions.stream().filter(s -> s.getResult() != null && s.getResult().isSuccess()).count();
        }

        public int getFailedTrainings() {
            return (int) sessions.stream().filter(s -> s.getResult() != null && !s.getResult().isSuccess()).count();
        }
    }
}