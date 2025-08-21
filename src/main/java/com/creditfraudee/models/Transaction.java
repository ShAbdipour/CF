package com.creditfraudee.models;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Objects;

public class Transaction {
    private Long id;
    private String transactionId;
    private Long customerId;
    private String customerName;
    private String cardNumber; // Encrypted
    private BigDecimal amount;
    private String currency;
    private TransactionType type;
    private TransactionStatus status;
    private String merchantName;
    private String merchantCategory;
    private String location;
    private String country;
    private LocalDateTime transactionTime;
    private LocalDateTime processedTime;
    private String description;
    private Double fraudScore;
    private boolean isFraudulent;
    private String fraudReason;
    private String ipAddress;
    private String userAgent;
    private String deviceId;
    private Double latitude;
    private Double longitude;
    private String authorizationCode;
    private String responseCode;
    private BigDecimal accountBalance;
    private Integer daysSinceLastTransaction;
    private Integer transactionCountToday;
    private BigDecimal avgTransactionAmount;
    private String riskLevel;

    public enum TransactionType {
        PURCHASE("خرید"),
        WITHDRAWAL("برداشت"),
        DEPOSIT("واریز"),
        TRANSFER("انتقال"),
        PAYMENT("پرداخت"),
        REFUND("بازگشت وجه"),
        SUBSCRIPTION("اشتراک"),
        ONLINE_PURCHASE("خرید آنلاین"),
        ATM_WITHDRAWAL("برداشت از خودپرداز");

        private final String persianName;

        TransactionType(String persianName) {
            this.persianName = persianName;
        }

        public String getPersianName() {
            return persianName;
        }
    }

    public enum TransactionStatus {
        PENDING("در انتظار"),
        APPROVED("تایید شده"),
        DECLINED("رد شده"),
        FRAUD_SUSPECTED("مشکوک به تقلب"),
        BLOCKED("مسدود شده"),
        REVERSED("برگشت خورده"),
        COMPLETED("تکمیل شده");

        private final String persianName;

        TransactionStatus(String persianName) {
            this.persianName = persianName;
        }

        public String getPersianName() {
            return persianName;
        }
    }

    // Constructors
    public Transaction() {
        this.currency = "IRR";
        this.transactionTime = LocalDateTime.now();
        this.processedTime = LocalDateTime.now();
        this.status = TransactionStatus.PENDING;
        this.isFraudulent = false;
    }

    public Transaction(String transactionId, Long customerId, BigDecimal amount, TransactionType type) {
        this();
        this.transactionId = transactionId;
        this.customerId = customerId;
        this.amount = amount;
        this.type = type;
    }

    // Getters and Setters
    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getTransactionId() {
        return transactionId;
    }

    public void setTransactionId(String transactionId) {
        this.transactionId = transactionId;
    }

    public Long getCustomerId() {
        return customerId;
    }

    public void setCustomerId(Long customerId) {
        this.customerId = customerId;
    }

    public String getCustomerName() {
        return customerName;
    }

    public void setCustomerName(String customerName) {
        this.customerName = customerName;
    }

    public String getCardNumber() {
        return cardNumber;
    }

    public void setCardNumber(String cardNumber) {
        this.cardNumber = cardNumber;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public void setAmount(BigDecimal amount) {
        this.amount = amount;
    }

    public String getCurrency() {
        return currency;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
    }

    public TransactionType getType() {
        return type;
    }

    public void setType(TransactionType type) {
        this.type = type;
    }

    public TransactionStatus getStatus() {
        return status;
    }

    public void setStatus(TransactionStatus status) {
        this.status = status;
    }

    public String getMerchantName() {
        return merchantName;
    }

    public void setMerchantName(String merchantName) {
        this.merchantName = merchantName;
    }

    public String getMerchantCategory() {
        return merchantCategory;
    }

    public void setMerchantCategory(String merchantCategory) {
        this.merchantCategory = merchantCategory;
    }

    public String getLocation() {
        return location;
    }

    public void setLocation(String location) {
        this.location = location;
    }

    public String getCountry() {
        return country;
    }

    public void setCountry(String country) {
        this.country = country;
    }

    public LocalDateTime getTransactionTime() {
        return transactionTime;
    }

    public void setTransactionTime(LocalDateTime transactionTime) {
        this.transactionTime = transactionTime;
    }

    public LocalDateTime getProcessedTime() {
        return processedTime;
    }

    public void setProcessedTime(LocalDateTime processedTime) {
        this.processedTime = processedTime;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public Double getFraudScore() {
        return fraudScore;
    }

    public void setFraudScore(Double fraudScore) {
        this.fraudScore = fraudScore;
    }

    public boolean isFraudulent() {
        return isFraudulent;
    }

    public void setFraudulent(boolean fraudulent) {
        isFraudulent = fraudulent;
    }

    public String getFraudReason() {
        return fraudReason;
    }

    public void setFraudReason(String fraudReason) {
        this.fraudReason = fraudReason;
    }

    public String getIpAddress() {
        return ipAddress;
    }

    public void setIpAddress(String ipAddress) {
        this.ipAddress = ipAddress;
    }

    public String getUserAgent() {
        return userAgent;
    }

    public void setUserAgent(String userAgent) {
        this.userAgent = userAgent;
    }

    public String getDeviceId() {
        return deviceId;
    }

    public void setDeviceId(String deviceId) {
        this.deviceId = deviceId;
    }

    public Double getLatitude() {
        return latitude;
    }

    public void setLatitude(Double latitude) {
        this.latitude = latitude;
    }

    public Double getLongitude() {
        return longitude;
    }

    public void setLongitude(Double longitude) {
        this.longitude = longitude;
    }

    public String getAuthorizationCode() {
        return authorizationCode;
    }

    public void setAuthorizationCode(String authorizationCode) {
        this.authorizationCode = authorizationCode;
    }

    public String getResponseCode() {
        return responseCode;
    }

    public void setResponseCode(String responseCode) {
        this.responseCode = responseCode;
    }

    public BigDecimal getAccountBalance() {
        return accountBalance;
    }

    public void setAccountBalance(BigDecimal accountBalance) {
        this.accountBalance = accountBalance;
    }

    public Integer getDaysSinceLastTransaction() {
        return daysSinceLastTransaction;
    }

    public void setDaysSinceLastTransaction(Integer daysSinceLastTransaction) {
        this.daysSinceLastTransaction = daysSinceLastTransaction;
    }

    public Integer getTransactionCountToday() {
        return transactionCountToday;
    }

    public void setTransactionCountToday(Integer transactionCountToday) {
        this.transactionCountToday = transactionCountToday;
    }

    public BigDecimal getAvgTransactionAmount() {
        return avgTransactionAmount;
    }

    public void setAvgTransactionAmount(BigDecimal avgTransactionAmount) {
        this.avgTransactionAmount = avgTransactionAmount;
    }

    public String getRiskLevel() {
        return riskLevel;
    }

    public void setRiskLevel(String riskLevel) {
        this.riskLevel = riskLevel;
    }

    // Helper methods
    public String getMaskedCardNumber() {
        if (cardNumber == null || cardNumber.length() < 16) {
            return "****-****-****-****";
        }
        return cardNumber.substring(0, 4) + "-****-****-" + cardNumber.substring(12);
    }

    public String getRiskLevelPersian() {
        if (riskLevel == null) return "نامشخص";
        switch (riskLevel.toUpperCase()) {
            case "LOW": return "پایین";
            case "MEDIUM": return "متوسط";
            case "HIGH": return "بالا";
            case "CRITICAL": return "بحرانی";
            default: return riskLevel;
        }
    }

    public boolean isHighRisk() {
        return fraudScore != null && fraudScore > 0.7;
    }

    public boolean isRecentTransaction() {
        return transactionTime.isAfter(LocalDateTime.now().minusHours(24));
    }

    public boolean isLargeAmount() {
        return amount.compareTo(new BigDecimal("10000000")) > 0; // 10M IRR
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Transaction that = (Transaction) o;
        return Objects.equals(transactionId, that.transactionId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(transactionId);
    }

    @Override
    public String toString() {
        return "Transaction{" +
                "id=" + id +
                ", transactionId='" + transactionId + '\'' +
                ", customerId=" + customerId +
                ", amount=" + amount +
                ", type=" + type +
                ", status=" + status +
                ", fraudScore=" + fraudScore +
                '}';
    }
}
