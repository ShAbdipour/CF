package com.creditfraudee.utils;

import com.creditfraudee.models.User;
import com.creditfraudee.models.Transaction;
import com.creditfraudee.models.Customer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.regex.Pattern;

public class ValidationUtil {
    private static final Logger logger = LoggerFactory.getLogger(ValidationUtil.class);
    private static ValidationUtil instance;

    // Regex patterns
    private static final Pattern EMAIL_PATTERN = Pattern.compile(
            "^[a-zA-Z0-9_+&*-]+(?:\\.[a-zA-Z0-9_+&*-]+)*@(?:[a-zA-Z0-9-]+\\.)+[a-zA-Z]{2,7}$"
    );

    private static final Pattern PHONE_PATTERN = Pattern.compile(
            "^(\\+98|0)?9\\d{9}$" // Iranian mobile number pattern
    );

    private static final Pattern CARD_NUMBER_PATTERN = Pattern.compile(
            "^\\d{16}$" // 16-digit card number
    );

    private static final Pattern NATIONAL_ID_PATTERN = Pattern.compile(
            "^\\d{10}$" // Iranian national ID pattern
    );

    private static final Pattern USERNAME_PATTERN = Pattern.compile(
            "^[a-zA-Z0-9_]{3,20}$"
    );

    private static final Pattern IP_ADDRESS_PATTERN = Pattern.compile(
            "^(?:(?:25[0-5]|2[0-4][0-9]|[01]?[0-9][0-9]?)\\.){3}(?:25[0-5]|2[0-4][0-9]|[01]?[0-9][0-9]?)$"
    );

    private ValidationUtil() {}

    public static synchronized ValidationUtil getInstance() {
        if (instance == null) {
            instance = new ValidationUtil();
        }
        return instance;
    }

    /**
     * Validate email format
     */
    public boolean isValidEmail(String email) {
        return email != null && EMAIL_PATTERN.matcher(email).matches();
    }

    /**
     * Validate phone number format (Iranian)
     */
    public boolean isValidPhoneNumber(String phoneNumber) {
        return phoneNumber != null && PHONE_PATTERN.matcher(phoneNumber).matches();
    }

    /**
     * Validate card number format
     */
    public boolean isValidCardNumber(String cardNumber) {
        if (cardNumber == null) return false;

        // Remove spaces and dashes
        String cleanCardNumber = cardNumber.replaceAll("[\\s-]", "");

        // Check format
        if (!CARD_NUMBER_PATTERN.matcher(cleanCardNumber).matches()) {
            return false;
        }

        // Luhn algorithm validation
        return isValidLuhn(cleanCardNumber);
    }

    /**
     * Validate Iranian national ID
     */
    public boolean isValidNationalId(String nationalId) {
        if (nationalId == null || !NATIONAL_ID_PATTERN.matcher(nationalId).matches()) {
            return false;
        }

        // Check for all same digits
        if (nationalId.matches("(\\d)\\1{9}")) {
            return false;
        }

        // Calculate checksum
        int sum = 0;
        for (int i = 0; i < 9; i++) {
            sum += Character.getNumericValue(nationalId.charAt(i)) * (10 - i);
        }

        int remainder = sum % 11;
        int checkDigit = Character.getNumericValue(nationalId.charAt(9));

        return (remainder < 2 && checkDigit == remainder) ||
                (remainder >= 2 && checkDigit == 11 - remainder);
    }

    /**
     * Validate username format
     */
    public boolean isValidUsername(String username) {
        return username != null && USERNAME_PATTERN.matcher(username).matches();
    }

    /**
     * Validate password strength
     */
    public PasswordStrength validatePasswordStrength(String password) {
        if (password == null || password.isEmpty()) {
            return new PasswordStrength(false, 0, "رمز عبور نمی‌تواند خالی باشد");
        }

        int score = 0;
        StringBuilder feedback = new StringBuilder();

        // Length check
        if (password.length() < 8) {
            feedback.append("رمز عبور باید حداقل 8 کاراکتر باشد. ");
        } else if (password.length() >= 12) {
            score += 2;
        } else {
            score += 1;
        }

        // Uppercase check
        if (password.matches(".*[A-Z].*")) {
            score += 1;
        } else {
            feedback.append("رمز عبور باید حداقل یک حرف بزرگ داشته باشد. ");
        }

        // Lowercase check
        if (password.matches(".*[a-z].*")) {
            score += 1;
        } else {
            feedback.append("رمز عبور باید حداقل یک حرف کوچک داشته باشد. ");
        }

        // Number check
        if (password.matches(".*\\d.*")) {
            score += 1;
        } else {
            feedback.append("رمز عبور باید حداقل یک عدد داشته باشد. ");
        }

        // Special character check
        if (password.matches(".*[!@#$%^&*()_+\\-=\\[\\]{};':\"\\\\|,.<>/?].*")) {
            score += 1;
        } else {
            feedback.append("رمز عبور باید حداقل یک کاراکتر خاص داشته باشد. ");
        }

        // Common password check
        if (isCommonPassword(password)) {
            score = Math.max(0, score - 2);
            feedback.append("این رمز عبور بسیار رایج است. ");
        }

        boolean isValid = score >= 4 && password.length() >= 8;
        String strengthText = getPasswordStrengthText(score);

        return new PasswordStrength(isValid, score,
                feedback.length() > 0 ? feedback.toString() : strengthText);
    }

    /**
     * Validate IP address format
     */
    public boolean isValidIpAddress(String ipAddress) {
        return ipAddress != null && IP_ADDRESS_PATTERN.matcher(ipAddress).matches();
    }

    /**
     * Validate transaction data
     */
    public ValidationResult validateTransaction(Transaction transaction) {
        ValidationResult result = new ValidationResult();

        if (transaction == null) {
            result.addError("تراکنش نمی‌تواند خالی باشد");
            return result;
        }

        // Transaction ID validation
        if (isBlank(transaction.getTransactionId())) {
            result.addError("شناسه تراکنش الزامی است");
        }

        // Customer ID validation
        if (transaction.getCustomerId() == null || transaction.getCustomerId() <= 0) {
            result.addError("شناسه مشتری معتبر نیست");
        }

        // Amount validation
        if (transaction.getAmount() == null || transaction.getAmount().compareTo(BigDecimal.ZERO) <= 0) {
            result.addError("مبلغ تراکنش باید بزرگتر از صفر باشد");
        } else if (transaction.getAmount().compareTo(new BigDecimal("1000000000")) > 0) {
            result.addError("مبلغ تراکنش بیش از حد مجاز است");
        }

        // Card number validation
        if (!isBlank(transaction.getCardNumber()) && !isValidCardNumber(transaction.getCardNumber())) {
            result.addError("شماره کارت معتبر نیست");
        }

        // Transaction type validation
        if (transaction.getType() == null) {
            result.addError("نوع تراکنش الزامی است");
        }

        // Transaction time validation
        if (transaction.getTransactionTime() == null) {
            result.addError("زمان تراکنش الزامی است");
        } else if (transaction.getTransactionTime().isAfter(LocalDateTime.now().plusMinutes(5))) {
            result.addError("زمان تراکنش نمی‌تواند در آینده باشد");
        }

        // IP address validation
        if (!isBlank(transaction.getIpAddress()) && !isValidIpAddress(transaction.getIpAddress())) {
            result.addError("آدرس IP معتبر نیست");
        }

        // Fraud score validation
        if (transaction.getFraudScore() != null &&
                (transaction.getFraudScore() < 0 || transaction.getFraudScore() > 1)) {
            result.addError("امتیاز تقلب باید بین 0 و 1 باشد");
        }

        return result;
    }

    /**
     * Validate user data
     */
    public ValidationResult validateUser(User user) {
        ValidationResult result = new ValidationResult();

        if (user == null) {
            result.addError("کاربر نمی‌تواند خالی باشد");
            return result;
        }

        // Username validation
        if (isBlank(user.getUsername())) {
            result.addError("نام کاربری الزامی است");
        } else if (!isValidUsername(user.getUsername())) {
            result.addError("نام کاربری معتبر نیست");
        }

        // Email validation
        if (isBlank(user.getEmail())) {
            result.addError("ایمیل الزامی است");
        } else if (!isValidEmail(user.getEmail())) {
            result.addError("ایمیل معتبر نیست");
        }

        // Phone number validation
        if (!isBlank(user.getPhoneNumber()) && !isValidPhoneNumber(user.getPhoneNumber())) {
            result.addError("شماره تلفن معتبر نیست");
        }

        // Role validation
        if (user.getRole() == null) {
            result.addError("نقش کاربر الزامی است");
        }

        return result;
    }

    /**
     * Validate customer data
     */
    public ValidationResult validateCustomer(Customer customer) {
        ValidationResult result = new ValidationResult();

        if (customer == null) {
            result.addError("مشتری نمی‌تواند خالی باشد");
            return result;
        }

        // Customer ID validation
        if (isBlank(customer.getCustomerId())) {
            result.addError("شناسه مشتری الزامی است");
        }

        // Email validation
        if (!isBlank(customer.getEmail()) && !isValidEmail(customer.getEmail())) {
            result.addError("ایمیل مشتری معتبر نیست");
        }

        // Phone number validation
        if (!isBlank(customer.getPhoneNumber()) && !isValidPhoneNumber(customer.getPhoneNumber())) {
            result.addError("شماره تلفن مشتری معتبر نیست");
        }

        // National ID validation
        if (!isBlank(customer.getNationalId()) && !isValidNationalId(customer.getNationalId())) {
            result.addError("کد ملی معتبر نیست");
        }

        // Date of birth validation
        if (customer.getDateOfBirth() != null && customer.getDateOfBirth().isAfter(LocalDate.now())) {
            result.addError("تاریخ تولد نمی‌تواند در آینده باشد");
        }

        // Monthly income validation
        if (customer.getMonthlyIncome() != null && customer.getMonthlyIncome().compareTo(BigDecimal.ZERO) < 0) {
            result.addError("درآمد ماهانه نمی‌تواند منفی باشد");
        }

        return result;
    }

    /**
     * Validate amount range
     */
    public boolean isValidAmountRange(BigDecimal amount, BigDecimal min, BigDecimal max) {
        if (amount == null) return false;
        if (min != null && amount.compareTo(min) < 0) return false;
        if (max != null && amount.compareTo(max) > 0) return false;
        return true;
    }

    /**
     * Validate date range
     */
    public boolean isValidDateRange(LocalDateTime date, LocalDateTime min, LocalDateTime max) {
        if (date == null) return false;
        if (min != null && date.isBefore(min)) return false;
        if (max != null && date.isAfter(max)) return false;
        return true;
    }

    // Helper methods
    private boolean isBlank(String str) {
        return str == null || str.trim().isEmpty();
    }

    private boolean isValidLuhn(String cardNumber) {
        int sum = 0;
        boolean alternate = false;

        for (int i = cardNumber.length() - 1; i >= 0; i--) {
            int n = Integer.parseInt(cardNumber.substring(i, i + 1));
            if (alternate) {
                n *= 2;
                if (n > 9) {
                    n = (n % 10) + 1;
                }
            }
            sum += n;
            alternate = !alternate;
        }

        return (sum % 10 == 0);
    }

    private boolean isCommonPassword(String password) {
        String[] commonPasswords = {
                "password", "123456", "password123", "admin", "qwerty",
                "letmein", "welcome", "monkey", "1234567890", "abc123"
        };

        String lowerPassword = password.toLowerCase();
        for (String common : commonPasswords) {
            if (lowerPassword.contains(common)) {
                return true;
            }
        }
        return false;
    }

    private String getPasswordStrengthText(int score) {
        return switch (score) {
            case 0, 1 -> "بسیار ضعیف";
            case 2, 3 -> "ضعیف";
            case 4, 5 -> "متوسط";
            case 6, 7 -> "قوی";
            default -> "بسیار قوی";
        };
    }

    // Inner classes for validation results
    public static class ValidationResult {
        private boolean valid = true;
        private java.util.List<String> errors = new java.util.ArrayList<>();
        private java.util.List<String> warnings = new java.util.ArrayList<>();

        public boolean isValid() {
            return valid && errors.isEmpty();
        }

        public void addError(String error) {
            errors.add(error);
            valid = false;
        }

        public void addWarning(String warning) {
            warnings.add(warning);
        }

        public java.util.List<String> getErrors() {
            return errors;
        }

        public java.util.List<String> getWarnings() {
            return warnings;
        }

        public String getErrorsAsString() {
            return String.join(", ", errors);
        }

        public String getWarningsAsString() {
            return String.join(", ", warnings);
        }

        public boolean hasErrors() {
            return !errors.isEmpty();
        }

        public boolean hasWarnings() {
            return !warnings.isEmpty();
        }
    }

    public static class PasswordStrength {
        private final boolean valid;
        private final int score;
        private final String feedback;

        public PasswordStrength(boolean valid, int score, String feedback) {
            this.valid = valid;
            this.score = score;
            this.feedback = feedback;
        }

        public boolean isValid() {
            return valid;
        }

        public int getScore() {
            return score;
        }

        public String getFeedback() {
            return feedback;
        }

        public String getStrengthLevel() {
            if (score <= 1) return "بسیار ضعیف";
            if (score <= 3) return "ضعیف";
            if (score <= 5) return "متوسط";
            if (score <= 7) return "قوی";
            return "بسیار قوی";
        }

        public double getStrengthPercentage() {
            return Math.min(100.0, (score / 8.0) * 100);
        }
    }

    // Specific validation methods for business logic
    public boolean isValidTransactionAmount(BigDecimal amount, String merchantCategory) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            return false;
        }

        // Category-specific limits
        BigDecimal limit = switch (merchantCategory != null ? merchantCategory.toLowerCase() : "") {
            case "grocery", "food" -> new BigDecimal("5000000"); // 5M IRR
            case "gas", "fuel" -> new BigDecimal("2000000"); // 2M IRR
            case "atm" -> new BigDecimal("10000000"); // 10M IRR
            case "online" -> new BigDecimal("50000000"); // 50M IRR
            default -> new BigDecimal("100000000"); // 100M IRR
        };

        return amount.compareTo(limit) <= 0;
    }

    public boolean isValidTransactionTime(LocalDateTime transactionTime, LocalDateTime lastTransactionTime) {
        if (transactionTime == null) return false;

        // Transaction cannot be in future (with 5 minutes tolerance)
        if (transactionTime.isAfter(LocalDateTime.now().plusMinutes(5))) {
            return false;
        }

        // Check minimum time between transactions (prevent duplicate/rapid transactions)
        if (lastTransactionTime != null) {
            long secondsBetween = java.time.Duration.between(lastTransactionTime, transactionTime).getSeconds();
            if (secondsBetween < 1) { // Less than 1 second between transactions
                return false;
            }
        }

        return true;
    }

    public boolean isValidMerchantCategory(String category) {
        if (isBlank(category)) return false;

        String[] validCategories = {
                "grocery", "food", "gas", "fuel", "retail", "online", "atm",
                "restaurant", "hotel", "travel", "entertainment", "health",
                "education", "utilities", "insurance", "government"
        };

        return java.util.Arrays.asList(validCategories).contains(category.toLowerCase());
    }

    public boolean isValidCountryCode(String countryCode) {
        if (isBlank(countryCode)) return true; // Optional field

        // List of valid ISO 3166-1 alpha-2 country codes (partial list)
        String[] validCodes = {
                "IR", "US", "GB", "DE", "FR", "IT", "ES", "CA", "AU", "JP",
                "CN", "IN", "BR", "RU", "KR", "MX", "TR", "SA", "AE", "EG"
        };

        return java.util.Arrays.asList(validCodes).contains(countryCode.toUpperCase());
    }

    public boolean isValidCurrency(String currency) {
        if (isBlank(currency)) return false;

        String[] validCurrencies = {
                "IRR", "USD", "EUR", "GBP", "JPY", "CAD", "AUD", "CHF", "CNY", "AED"
        };

        return java.util.Arrays.asList(validCurrencies).contains(currency.toUpperCase());
    }

    public boolean isReasonableTransactionLocation(String location, String customerCity) {
        // This is a simplified check - in real implementation, you'd use geolocation services
        if (isBlank(location)) return true; // Optional field

        // Basic validation - location should not be suspicious keywords
        String lowerLocation = location.toLowerCase();
        String[] suspiciousLocations = {
                "unknown", "test", "fake", "temp", "temporary", "null"
        };

        for (String suspicious : suspiciousLocations) {
            if (lowerLocation.contains(suspicious)) {
                return false;
            }
        }

        return true;
    }

    // Sanitization methods
    public String sanitizeInput(String input) {
        if (input == null) return null;

        // Remove potentially dangerous characters
        return input.replaceAll("[<>\"'%;()&+]", "")
                .trim()
                .substring(0, Math.min(input.length(), 255)); // Limit length
    }

    public String sanitizeCardNumber(String cardNumber) {
        if (cardNumber == null) return null;

        // Remove all non-digit characters
        String cleaned = cardNumber.replaceAll("[^\\d]", "");

        // Validate length
        if (cleaned.length() != 16) {
            return null;
        }

        return cleaned;
    }

    public String sanitizeEmail(String email) {
        if (email == null) return null;

        String sanitized = email.toLowerCase().trim();
        return isValidEmail(sanitized) ? sanitized : null;
    }

    public String sanitizePhoneNumber(String phoneNumber) {
        if (phoneNumber == null) return null;

        // Remove all non-digit characters except +
        String cleaned = phoneNumber.replaceAll("[^\\d+]", "");

        // Normalize Iranian phone numbers
        if (cleaned.startsWith("0098")) {
            cleaned = "+98" + cleaned.substring(4);
        } else if (cleaned.startsWith("98") && !cleaned.startsWith("+98")) {
            cleaned = "+98" + cleaned.substring(2);
        } else if (cleaned.startsWith("09")) {
            cleaned = "+98" + cleaned.substring(1);
        }

        return isValidPhoneNumber(cleaned) ? cleaned : null;
    }
}
