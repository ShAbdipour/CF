package com.creditfraudee.models;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

public class FraudScore {
    private Long id;
    private Long transactionId;
    private String algorithm;
    private Double score;
    private String riskLevel;
    private Map<String, Double> features;
    private String explanation;
    private boolean isManualReview;
    private LocalDateTime calculatedAt;
    private String modelVersion;
    private Double threshold;
    private boolean isApproved;
    private String reviewerNotes;
    private Long reviewerId;
    private LocalDateTime reviewedAt;

    public enum RiskLevel {
        LOW("پایین", 0.0, 0.3),
        MEDIUM("متوسط", 0.3, 0.7),
        HIGH("بالا", 0.7, 0.9),
        CRITICAL("بحرانی", 0.9, 1.0);

        private final String persianName;
        private final double minScore;
        private final double maxScore;

        RiskLevel(String persianName, double minScore, double maxScore) {
            this.persianName = persianName;
            this.minScore = minScore;
            this.maxScore = maxScore;
        }

        public String getPersianName() { return persianName; }
        public double getMinScore() { return minScore; }
        public double getMaxScore() { return maxScore; }

        public static RiskLevel fromScore(double score) {
            for (RiskLevel level : values()) {
                if (score >= level.minScore && score <= level.maxScore) {
                    return level;
                }
            }
            return LOW;
        }
    }

    // Constructors
    public FraudScore() {
        this.calculatedAt = LocalDateTime.now();
        this.features = new HashMap<>();
        this.isManualReview = false;
        this.isApproved = false;
    }

    public FraudScore(Long transactionId, String algorithm, Double score) {
        this();
        this.transactionId = transactionId;
        this.algorithm = algorithm;
        this.score = score;
        this.riskLevel = RiskLevel.fromScore(score).name();
    }

    // Getters and Setters
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getTransactionId() { return transactionId; }
    public void setTransactionId(Long transactionId) { this.transactionId = transactionId; }

    public String getAlgorithm() { return algorithm; }
    public void setAlgorithm(String algorithm) { this.algorithm = algorithm; }

    public Double getScore() { return score; }
    public void setScore(Double score) {
        this.score = score;
        if (score != null) {
            this.riskLevel = RiskLevel.fromScore(score).name();
        }
    }

    public String getRiskLevel() { return riskLevel; }
    public void setRiskLevel(String riskLevel) { this.riskLevel = riskLevel; }

    public Map<String, Double> getFeatures() { return features; }
    public void setFeatures(Map<String, Double> features) { this.features = features; }

    public String getExplanation() { return explanation; }
    public void setExplanation(String explanation) { this.explanation = explanation; }

    public boolean isManualReview() { return isManualReview; }
    public void setManualReview(boolean manualReview) { isManualReview = manualReview; }

    public LocalDateTime getCalculatedAt() { return calculatedAt; }
    public void setCalculatedAt(LocalDateTime calculatedAt) { this.calculatedAt = calculatedAt; }

    public String getModelVersion() { return modelVersion; }
    public void setModelVersion(String modelVersion) { this.modelVersion = modelVersion; }

    public Double getThreshold() { return threshold; }
    public void setThreshold(Double threshold) { this.threshold = threshold; }

    public boolean isApproved() { return isApproved; }
    public void setApproved(boolean approved) { isApproved = approved; }

    public String getReviewerNotes() { return reviewerNotes; }
    public void setReviewerNotes(String reviewerNotes) { this.reviewerNotes = reviewerNotes; }

    public Long getReviewerId() { return reviewerId; }
    public void setReviewerId(Long reviewerId) { this.reviewerId = reviewerId; }

    public LocalDateTime getReviewedAt() { return reviewedAt; }
    public void setReviewedAt(LocalDateTime reviewedAt) { this.reviewedAt = reviewedAt; }

    // Helper methods
    public String getRiskLevelPersian() {
        try {
            return RiskLevel.valueOf(riskLevel).getPersianName();
        } catch (Exception e) {
            return riskLevel;
        }
    }

    public boolean isFraudulent() {
        return threshold != null && score != null && score > threshold;
    }

    public boolean requiresManualReview() {
        return isManualReview || (score != null && score > 0.5 && score < 0.8);
    }

    public void addFeature(String featureName, Double value) {
        if (features == null) features = new HashMap<>();
        features.put(featureName, value);
    }

    public Double getFeature(String featureName) {
        return features != null ? features.get(featureName) : null;
    }

    public String getScoreDisplay() {
        if (score == null) return "N/A";
        return String.format("%.2f%%", score * 100);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        FraudScore that = (FraudScore) o;
        return Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }

    @Override
    public String toString() {
        return "FraudScore{" +
                "id=" + id +
                ", transactionId=" + transactionId +
                ", algorithm='" + algorithm + '\'' +
                ", score=" + score +
                ", riskLevel='" + riskLevel + '\'' +
                '}';
    }
}
