package com.creditfraudee.config;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class AppConfig {
    private static final Logger logger = LoggerFactory.getLogger(AppConfig.class);
    private static AppConfig instance;
    private Properties appProperties;
    private ExecutorService executorService;
    private ScheduledExecutorService scheduledExecutorService;

    // Application settings
    private String appName;
    private String appVersion;
    private String defaultLanguage;
    private String defaultTheme;
    private boolean darkModeEnabled;
    private int maxLoginAttempts;
    private int sessionTimeoutMinutes;
    private double fraudThreshold;
    private boolean enableNotifications;
    private boolean enableTwoFactor;
    private String jwtSecret;
    private int jwtExpirationHours;
    private String encryptionKey;
    private boolean debugMode;

    private AppConfig() {
        loadProperties();
        initializeExecutors();
        loadSettings();
    }

    public static synchronized AppConfig getInstance() {
        if (instance == null) {
            instance = new AppConfig();
        }
        return instance;
    }

    private void loadProperties() {
        appProperties = new Properties();
        try (InputStream input = getClass().getResourceAsStream("/application.properties")) {
            if (input == null) {
                logger.info("application.properties not found, using default values");
                setDefaultProperties();
            } else {
                appProperties.load(input);
                logger.info("Application properties loaded successfully");
            }
        } catch (IOException e) {
            logger.error("Error loading application properties", e);
            setDefaultProperties();
        }
    }

    private void setDefaultProperties() {
        appProperties.setProperty("app.name", "Credit Fraud Detection System");
        appProperties.setProperty("app.version", "1.0.0");
        appProperties.setProperty("app.defaultLanguage", "fa");
        appProperties.setProperty("app.defaultTheme", "light");
        appProperties.setProperty("app.darkModeEnabled", "true");
        appProperties.setProperty("security.maxLoginAttempts", "5");
        appProperties.setProperty("security.sessionTimeoutMinutes", "60");
        appProperties.setProperty("fraud.threshold", "0.7");
        appProperties.setProperty("notifications.enabled", "true");
        appProperties.setProperty("security.twoFactorEnabled", "false");
        appProperties.setProperty("jwt.secret", "mySecretKey123456789");
        appProperties.setProperty("jwt.expirationHours", "24");
        appProperties.setProperty("encryption.key", "MyEncryptionKey123");
        appProperties.setProperty("app.debugMode", "false");
    }

    private void initializeExecutors() {
        // Thread pool for background tasks
        executorService = Executors.newFixedThreadPool(
                Runtime.getRuntime().availableProcessors() * 2);

        // Scheduled executor for periodic tasks
        scheduledExecutorService = Executors.newScheduledThreadPool(2);

        logger.info("Thread pools initialized");
    }

    private void loadSettings() {
        appName = appProperties.getProperty("app.name");
        appVersion = appProperties.getProperty("app.version");
        defaultLanguage = appProperties.getProperty("app.defaultLanguage");
        defaultTheme = appProperties.getProperty("app.defaultTheme");
        darkModeEnabled = Boolean.parseBoolean(appProperties.getProperty("app.darkModeEnabled"));
        maxLoginAttempts = Integer.parseInt(appProperties.getProperty("security.maxLoginAttempts"));
        sessionTimeoutMinutes = Integer.parseInt(appProperties.getProperty("security.sessionTimeoutMinutes"));
        fraudThreshold = Double.parseDouble(appProperties.getProperty("fraud.threshold"));
        enableNotifications = Boolean.parseBoolean(appProperties.getProperty("notifications.enabled"));
        enableTwoFactor = Boolean.parseBoolean(appProperties.getProperty("security.twoFactorEnabled"));
        jwtSecret = appProperties.getProperty("jwt.secret");
        jwtExpirationHours = Integer.parseInt(appProperties.getProperty("jwt.expirationHours"));
        encryptionKey = appProperties.getProperty("encryption.key");
        debugMode = Boolean.parseBoolean(appProperties.getProperty("app.debugMode"));
    }

    // Getters
    public String getAppName() { return appName; }
    public String getAppVersion() { return appVersion; }
    public String getDefaultLanguage() { return defaultLanguage; }
    public String getDefaultTheme() { return defaultTheme; }
    public boolean isDarkModeEnabled() { return darkModeEnabled; }
    public int getMaxLoginAttempts() { return maxLoginAttempts; }
    public int getSessionTimeoutMinutes() { return sessionTimeoutMinutes; }
    public double getFraudThreshold() { return fraudThreshold; }
    public boolean isNotificationsEnabled() { return enableNotifications; }
    public boolean isTwoFactorEnabled() { return enableTwoFactor; }
    public String getJwtSecret() { return jwtSecret; }
    public int getJwtExpirationHours() { return jwtExpirationHours; }
    public String getEncryptionKey() { return encryptionKey; }
    public boolean isDebugMode() { return debugMode; }

    public ExecutorService getExecutorService() { return executorService; }
    public ScheduledExecutorService getScheduledExecutorService() { return scheduledExecutorService; }

    // Setters for runtime configuration
    public void setDefaultLanguage(String language) {
        this.defaultLanguage = language;
        appProperties.setProperty("app.defaultLanguage", language);
    }

    public void setDefaultTheme(String theme) {
        this.defaultTheme = theme;
        appProperties.setProperty("app.defaultTheme", theme);
    }

    public void setDarkModeEnabled(boolean enabled) {
        this.darkModeEnabled = enabled;
        appProperties.setProperty("app.darkModeEnabled", String.valueOf(enabled));
    }

    public void setFraudThreshold(double threshold) {
        this.fraudThreshold = threshold;
        appProperties.setProperty("fraud.threshold", String.valueOf(threshold));
    }

    public void setNotificationsEnabled(boolean enabled) {
        this.enableNotifications = enabled;
        appProperties.setProperty("notifications.enabled", String.valueOf(enabled));
    }

    public void setTwoFactorEnabled(boolean enabled) {
        this.enableTwoFactor = enabled;
        appProperties.setProperty("security.twoFactorEnabled", String.valueOf(enabled));
    }

    // Utility methods
    public String getProperty(String key) {
        return appProperties.getProperty(key);
    }

    public String getProperty(String key, String defaultValue) {
        return appProperties.getProperty(key, defaultValue);
    }

    public void setProperty(String key, String value) {
        appProperties.setProperty(key, value);
    }

    public boolean getBooleanProperty(String key, boolean defaultValue) {
        String value = appProperties.getProperty(key);
        return value != null ? Boolean.parseBoolean(value) : defaultValue;
    }

    public int getIntProperty(String key, int defaultValue) {
        String value = appProperties.getProperty(key);
        try {
            return value != null ? Integer.parseInt(value) : defaultValue;
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    public double getDoubleProperty(String key, double defaultValue) {
        String value = appProperties.getProperty(key);
        try {
            return value != null ? Double.parseDouble(value) : defaultValue;
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    // Resource management
    public void shutdown() {
        if (executorService != null && !executorService.isShutdown()) {
            executorService.shutdown();
            logger.info("Executor service shutdown");
        }

        if (scheduledExecutorService != null && !scheduledExecutorService.isShutdown()) {
            scheduledExecutorService.shutdown();
            logger.info("Scheduled executor service shutdown");
        }
    }

    // Configuration validation
    public boolean validateConfiguration() {
        boolean valid = true;

        if (fraudThreshold < 0 || fraudThreshold > 1) {
            logger.error("Invalid fraud threshold: {}", fraudThreshold);
            valid = false;
        }

        if (maxLoginAttempts <= 0) {
            logger.error("Invalid max login attempts: {}", maxLoginAttempts);
            valid = false;
        }

        if (sessionTimeoutMinutes <= 0) {
            logger.error("Invalid session timeout: {}", sessionTimeoutMinutes);
            valid = false;
        }

        if (jwtSecret == null || jwtSecret.length() < 16) {
            logger.error("JWT secret is too short or null");
            valid = false;
        }

        if (encryptionKey == null || encryptionKey.length() < 16) {
            logger.error("Encryption key is too short or null");
            valid = false;
        }

        return valid;
    }

    // Language support
    public enum SupportedLanguage {
        PERSIAN("fa", "فارسی"),
        ENGLISH("en", "English");

        private final String code;
        private final String displayName;

        SupportedLanguage(String code, String displayName) {
            this.code = code;
            this.displayName = displayName;
        }

        public String getCode() { return code; }
        public String getDisplayName() { return displayName; }

        public static SupportedLanguage fromCode(String code) {
            for (SupportedLanguage lang : values()) {
                if (lang.code.equals(code)) {
                    return lang;
                }
            }
            return PERSIAN; // Default
        }
    }

    // Theme support
    public enum Theme {
        LIGHT("light", "روشن"),
        DARK("dark", "تیره"),
        AUTO("auto", "خودکار");

        private final String code;
        private final String displayName;

        Theme(String code, String displayName) {
            this.code = code;
            this.displayName = displayName;
        }

        public String getCode() { return code; }
        public String getDisplayName() { return displayName; }

        public static Theme fromCode(String code) {
            for (Theme theme : values()) {
                if (theme.code.equals(code)) {
                    return theme;
                }
            }
            return LIGHT; // Default
        }
    }

    // Configuration export/import
    public Properties exportConfiguration() {
        return new Properties(appProperties);
    }

    public void importConfiguration(Properties newProperties) {
        appProperties.putAll(newProperties);
        loadSettings();
        logger.info("Configuration imported successfully");
    }

    // Logging configuration
    public void enableDebugMode() {
        this.debugMode = true;
        appProperties.setProperty("app.debugMode", "true");
        logger.info("Debug mode enabled");
    }

    public void disableDebugMode() {
        this.debugMode = false;
        appProperties.setProperty("app.debugMode", "false");
        logger.info("Debug mode disabled");
    }

    @Override
    public String toString() {
        return "AppConfig{" +
                "appName='" + appName + '\'' +
                ", appVersion='" + appVersion + '\'' +
                ", defaultLanguage='" + defaultLanguage + '\'' +
                ", defaultTheme='" + defaultTheme + '\'' +
                ", fraudThreshold=" + fraudThreshold +
                '}';
    }
}