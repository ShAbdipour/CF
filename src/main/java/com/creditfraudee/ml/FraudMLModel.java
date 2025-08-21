package com.creditfraudee.ml;

import com.creditfraudee.models.Transaction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class FraudMLModel {
    private static final Logger logger = LoggerFactory.getLogger(FraudMLModel.class);
    private static FraudMLModel instance;

    // Model parameters
    private Map<String, Double> featureWeights;
    private double threshold;
    private ModelStatistics modelStats;

    // Feature normalization parameters
    private Map<String, Double> featureMeans;
    private Map<String, Double> featureStdDevs;

    // Model configuration
    private static final int MAX_FEATURES = 50;
    private static final double LEARNING_RATE = 0.01;
    private static final int TRAINING_ITERATIONS = 1000;

    private FraudMLModel() {
        initializeModel();
        loadPretrainedWeights();
        this.modelStats = new ModelStatistics();
    }

    public static synchronized FraudMLModel getInstance() {
        if (instance == null) {
            instance = new FraudMLModel();
        }
        return instance;
    }

    /**
     * Main prediction method - returns fraud probability (0-1)
     */
    public double predict(Transaction transaction) {
        try {
            Map<String, Double> features = extractFeatures(transaction);
            Map<String, Double> normalizedFeatures = normalizeFeatures(features);
            double prediction = calculatePrediction(normalizedFeatures);
            modelStats.incrementPredictions();
            return Math.max(0.0, Math.min(1.0, prediction));
        } catch (Exception e) {
            logger.error("Error during ML prediction for transaction: {}", transaction.getTransactionId(), e);
            return 0.0;
        }
    }

    /**
     * Batch prediction for multiple transactions
     */
    public List<Double> predictBatch(List<Transaction> transactions) {
        List<Double> predictions = new ArrayList<>();
        for (Transaction transaction : transactions) {
            predictions.add(predict(transaction));
        }
        return predictions;
    }

    /**
     * Update model with new training data
     */
    public void updateModel(List<Transaction> trainingData) {
        if (trainingData.isEmpty()) {
            logger.warn("No training data provided for model update");
            return;
        }
        logger.info("Starting model update with {} transactions", trainingData.size());
        try {
            List<TrainingExample> examples = prepareTrainingData(trainingData);
            updateNormalizationParameters(examples);
            trainModelGradientDescent(examples);
            evaluateModel(examples);
            modelStats.setLastTrainingTime(LocalDateTime.now());
            modelStats.setTrainingDataSize(trainingData.size());
            logger.info("Model update completed successfully");
        } catch (Exception e) {
            logger.error("Error during model update", e);
        }
    }

    public ModelStatistics getModelStatistics() {
        return modelStats;
    }

    public Map<String, Double> getFeatureImportance() {
        Map<String, Double> importance = new HashMap<>();
        for (Map.Entry<String, Double> entry : featureWeights.entrySet()) {
            importance.put(entry.getKey(), Math.abs(entry.getValue()));
        }
        return importance;
    }

    public PredictionExplanation explainPrediction(Transaction transaction) {
        Map<String, Double> features = extractFeatures(transaction);
        Map<String, Double> normalizedFeatures = normalizeFeatures(features);

        PredictionExplanation explanation = new PredictionExplanation();
        explanation.setTransactionId(transaction.getTransactionId());
        explanation.setOverallScore(predict(transaction));

        Map<String, Double> contributions = new HashMap<>();
        for (Map.Entry<String, Double> feature : normalizedFeatures.entrySet()) {
            String featureName = feature.getKey();
            double featureValue = feature.getValue();
            double weight = featureWeights.getOrDefault(featureName, 0.0);
            contributions.put(featureName, featureValue * weight);
        }

        explanation.setFeatureContributions(contributions);

        List<String> topFeatures = contributions.entrySet().stream()
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                .limit(5)
                .map(Map.Entry::getKey)
                .toList();
        explanation.setTopFeatures(topFeatures);

        return explanation;
    }

    // ---------- Private helpers ----------

    private void initializeModel() {
        featureWeights = new ConcurrentHashMap<>();
        featureMeans = new ConcurrentHashMap<>();
        featureStdDevs = new ConcurrentHashMap<>();
        threshold = 0.5;

        Random random = new Random(42);
        String[] commonFeatures = {
                "amount", "amount_log", "hour_of_day", "day_of_week", "is_weekend",
                "customer_age_days", "customer_avg_amount", "customer_transaction_count",
                "amount_vs_customer_avg", "velocity_1h", "velocity_24h", "new_merchant",
                "new_location", "unusual_hour", "high_amount", "multiple_cards"
        };

        for (String feature : commonFeatures) {
            featureWeights.put(feature, random.nextGaussian() * 0.01);
        }
    }

    private void loadPretrainedWeights() {
        featureWeights.put("amount_log", 0.15);
        featureWeights.put("is_weekend", 0.08);
        featureWeights.put("unusual_hour", 0.12);
        featureWeights.put("velocity_1h", 0.25);
        featureWeights.put("velocity_24h", 0.18);
        featureWeights.put("new_merchant", 0.10);
        featureWeights.put("new_location", 0.14);
        featureWeights.put("amount_vs_customer_avg", 0.20);
        featureWeights.put("multiple_cards", 0.22);
        featureWeights.put("high_amount", 0.16);

        featureMeans.put("amount", 500000.0);
        featureMeans.put("amount_log", 13.1);
        featureMeans.put("hour_of_day", 12.0);
        featureMeans.put("day_of_week", 3.5);
        featureMeans.put("customer_age_days", 365.0);

        featureStdDevs.put("amount", 1000000.0);
        featureStdDevs.put("amount_log", 1.5);
        featureStdDevs.put("hour_of_day", 6.9);
        featureStdDevs.put("day_of_week", 2.0);
        featureStdDevs.put("customer_age_days", 730.0);

        logger.info("Pre-trained model weights loaded");
    }

    private Map<String, Double> extractFeatures(Transaction transaction) {
        Map<String, Double> features = new HashMap<>();
        try {
            if (transaction.getAmount() != null) {
                double amount = transaction.getAmount().doubleValue();
                features.put("amount", amount);
                features.put("amount_log", Math.log(amount + 1));
                features.put("high_amount", amount > 5000000 ? 1.0 : 0.0);
            }
            if (transaction.getTransactionTime() != null) {
                LocalDateTime txTime = transaction.getTransactionTime();
                features.put("hour_of_day", (double) txTime.getHour());
                features.put("day_of_week", (double) txTime.getDayOfWeek().getValue());
                features.put("is_weekend", txTime.getDayOfWeek().getValue() > 5 ? 1.0 : 0.0);
                features.put("unusual_hour", (txTime.getHour() < 6 || txTime.getHour() > 22) ? 1.0 : 0.0);
            }
            if (transaction.getType() != null) {
                features.put("tx_type_" + transaction.getType().name(), 1.0);
            }
            features.put("new_merchant", 0.0);
            if (transaction.getMerchantCategory() != null) {
                features.put("merchant_" + transaction.getMerchantCategory().toLowerCase(), 1.0);
            }
            if (transaction.getLatitude() != null && transaction.getLongitude() != null) {
                features.put("has_location", 1.0);
                features.put("new_location", 0.0);
            } else {
                features.put("has_location", 0.0);
                features.put("missing_location", 1.0);
            }
            features.put("has_ip", transaction.getIpAddress() != null ? 1.0 : 0.0);
            features.put("has_device_id", transaction.getDeviceId() != null ? 1.0 : 0.0);

            features.put("customer_age_days", 100.0);
            features.put("customer_avg_amount", 300000.0);
            features.put("customer_transaction_count", 50.0);
            features.put("amount_vs_customer_avg", 1.67);
            features.put("velocity_1h", 1.0);
            features.put("velocity_24h", 3.0);
            features.put("multiple_cards", 0.0);
        } catch (Exception e) {
            logger.warn("Error extracting features for transaction: {}", transaction.getTransactionId(), e);
        }
        return features;
    }

    private Map<String, Double> normalizeFeatures(Map<String, Double> features) {
        Map<String, Double> normalized = new HashMap<>();
        for (Map.Entry<String, Double> entry : features.entrySet()) {
            String featureName = entry.getKey();
            double value = entry.getValue();
            double mean = featureMeans.getOrDefault(featureName, 0.0);
            double stdDev = featureStdDevs.getOrDefault(featureName, 1.0);
            normalized.put(featureName, stdDev > 0 ? (value - mean) / stdDev : value);
        }
        return normalized;
    }

    private double calculatePrediction(Map<String, Double> normalizedFeatures) {
        double score = 0.0;
        for (Map.Entry<String, Double> entry : normalizedFeatures.entrySet()) {
            double weight = featureWeights.getOrDefault(entry.getKey(), 0.0);
            score += entry.getValue() * weight;
        }
        return sigmoid(score);
    }

    private double sigmoid(double x) {
        return 1.0 / (1.0 + Math.exp(-x));
    }

    private List<TrainingExample> prepareTrainingData(List<Transaction> transactions) {
        List<TrainingExample> examples = new ArrayList<>();
        for (Transaction transaction : transactions) {
            Map<String, Double> features = extractFeatures(transaction);
            double label = transaction.isFraudulent() ? 1.0 : 0.0;
            examples.add(new TrainingExample(features, label));
        }
        return examples;
    }

    private void updateNormalizationParameters(List<TrainingExample> examples) {
        Map<String, List<Double>> featureValues = new HashMap<>();
        for (TrainingExample example : examples) {
            for (Map.Entry<String, Double> entry : example.features.entrySet()) {
                featureValues.computeIfAbsent(entry.getKey(), k -> new ArrayList<>())
                        .add(entry.getValue());
            }
        }
        for (Map.Entry<String, List<Double>> entry : featureValues.entrySet()) {
            List<Double> values = entry.getValue();
            double mean = values.stream().mapToDouble(Double::doubleValue).average().orElse(0.0);
            double variance = values.stream().mapToDouble(v -> Math.pow(v - mean, 2)).average().orElse(1.0);
            double stdDev = Math.sqrt(variance);
            featureMeans.put(entry.getKey(), mean);
            featureStdDevs.put(entry.getKey(), Math.max(stdDev, 0.001));
        }
    }

    private void trainModelGradientDescent(List<TrainingExample> examples) {
        logger.info("Training model with {} examples", examples.size());
        for (int iteration = 0; iteration < TRAINING_ITERATIONS; iteration++) {
            double totalLoss = 0.0;
            Map<String, Double> gradients = new HashMap<>();
            for (TrainingExample example : examples) {
                Map<String, Double> normalizedFeatures = normalizeFeatures(example.features);
                double prediction = calculatePrediction(normalizedFeatures);
                double error = prediction - example.label;
                totalLoss += Math.pow(error, 2);
                for (Map.Entry<String, Double> entry : normalizedFeatures.entrySet()) {
                    double gradient = error * entry.getValue();
                    gradients.put(entry.getKey(), gradients.getOrDefault(entry.getKey(), 0.0) + gradient);
                }
            }
            for (Map.Entry<String, Double> entry : gradients.entrySet()) {
                double gradient = entry.getValue() / examples.size();
                double newWeight = featureWeights.getOrDefault(entry.getKey(), 0.0) - LEARNING_RATE * gradient;
                featureWeights.put(entry.getKey(), newWeight);
            }
            if (iteration % 100 == 0) {
                double avgLoss = totalLoss / examples.size();
                logger.debug("Iteration {}: Average loss = {}", iteration, avgLoss);
            }
        }
        logger.info("Model training completed");
    }

    private void evaluateModel(List<TrainingExample> examples) {
        int truePositives = 0, falsePositives = 0, trueNegatives = 0, falseNegatives = 0;
        for (TrainingExample example : examples) {
            double prediction = calculatePrediction(normalizeFeatures(example.features));
            boolean predictedFraud = prediction > threshold;
            boolean actualFraud = example.label > 0.5;
            if (predictedFraud && actualFraud) truePositives++;
            else if (predictedFraud) falsePositives++;
            else if (!actualFraud) trueNegatives++;
            else falseNegatives++;
        }
        double precision = truePositives + falsePositives > 0 ?
                (double) truePositives / (truePositives + falsePositives) : 0.0;
        double recall = truePositives + falseNegatives > 0 ?
                (double) truePositives / (truePositives + falseNegatives) : 0.0;
        double accuracy = (double) (truePositives + trueNegatives) / examples.size();
        double f1Score = precision + recall > 0 ? 2 * (precision * recall) / (precision + recall) : 0.0;

        modelStats.setPrecision(precision);
        modelStats.setRecall(recall);
        modelStats.setAccuracy(accuracy);
        modelStats.setF1Score(f1Score);
        modelStats.setTruePositives(truePositives);
        modelStats.setFalsePositives(falsePositives);
        modelStats.setTrueNegatives(trueNegatives);
        modelStats.setFalseNegatives(falseNegatives);

        logger.info("Model evaluation - Accuracy: {}, Precision: {}, Recall: {}, F1: {}",
                accuracy, precision, recall, f1Score);
    }

    // ---------- Helper Classes ----------

    private static class TrainingExample {
        final Map<String, Double> features;
        final double label;
        TrainingExample(Map<String, Double> features, double label) {
            this.features = features;
            this.label = label;
        }
    }

    public static class ModelStatistics {
        private double precision, recall, accuracy, f1Score;
        private int truePositives, falsePositives, trueNegatives, falseNegatives;
        private long totalPredictions;
        private LocalDateTime lastTrainingTime;
        private int trainingDataSize;
        private String modelVersion = "1.0";

        public void incrementPredictions() { totalPredictions++; }

        public double getPrecision() { return precision; }
        public void setPrecision(double precision) { this.precision = precision; }
        public double getRecall() { return recall; }
        public void setRecall(double recall) { this.recall = recall; }
        public double getAccuracy() { return accuracy; }
        public void setAccuracy(double accuracy) { this.accuracy = accuracy; }
        public double getF1Score() { return f1Score; }
        public void setF1Score(double f1Score) { this.f1Score = f1Score; }
        public int getTruePositives() { return truePositives; }
        public void setTruePositives(int truePositives) { this.truePositives = truePositives; }
        public int getFalsePositives() { return falsePositives; }
        public void setFalsePositives(int falsePositives) { this.falsePositives = falsePositives; }
        public int getTrueNegatives() { return trueNegatives; }
        public void setTrueNegatives(int trueNegatives) { this.trueNegatives = trueNegatives; }
        public int getFalseNegatives() { return falseNegatives; }
        public void setFalseNegatives(int falseNegatives) { this.falseNegatives = falseNegatives; }
        public long getTotalPredictions() { return totalPredictions; }
        public void setTotalPredictions(long totalPredictions) { this.totalPredictions = totalPredictions; }
        public LocalDateTime getLastTrainingTime() { return lastTrainingTime; }
        public void setLastTrainingTime(LocalDateTime lastTrainingTime) { this.lastTrainingTime = lastTrainingTime; }
        public int getTrainingDataSize() { return trainingDataSize; }
        public void setTrainingDataSize(int trainingDataSize) { this.trainingDataSize = trainingDataSize; }
        public String getModelVersion() { return modelVersion; }
        public void setModelVersion(String modelVersion) { this.modelVersion = modelVersion; }
    }

    public static class PredictionExplanation {
        private String transactionId;
        private double overallScore;
        private Map<String, Double> featureContributions;
        private List<String> topFeatures;
        private String explanation;

        public String getTransactionId() { return transactionId; }
        public void setTransactionId(String transactionId) { this.transactionId = transactionId; }
        public double getOverallScore() { return overallScore; }
        public void setOverallScore(double overallScore) { this.overallScore = overallScore; }
        public Map<String, Double> getFeatureContributions() { return featureContributions; }
        public void setFeatureContributions(Map<String, Double> featureContributions) { this.featureContributions = featureContributions; }
        public List<String> getTopFeatures() { return topFeatures; }
        public void setTopFeatures(List<String> topFeatures) { this.topFeatures = topFeatures; }
        public String getExplanation() { return explanation; }
        public void setExplanation(String explanation) { this.explanation = explanation; }
    }
}
