package com.creditfraudee;

import com.creditfraudee.config.AppConfig;
import com.creditfraudee.config.DatabaseConfig;
import com.creditfraudee.controllers.LoginController;
import com.creditfraudee.services.*;
import com.creditfraudee.ml.ModelTrainer;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.image.Image;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.Objects;

/**
 * Main Application Class for Credit Fraud Detection System
 *
 * این کلاس نقطه ورود اصلی برنامه است و مسئول راه‌اندازی کل سیستم می‌باشد
 */
public class MainApplication extends Application {
    private static final Logger logger = LoggerFactory.getLogger(MainApplication.class);

    // Application metadata
    private static final String APP_TITLE = "سیستم تشخیص تقلب اعتباری";
    private static final String APP_VERSION = "1.0.0";
    private static final String APP_ICON_PATH = "/images/app-icon.png";

    // Configuration and Services
    private AppConfig appConfig;
    private DatabaseConfig databaseConfig;
    private Stage primaryStage;

    // Services that need cleanup
    private AuthService authService;
    private DatabaseService databaseService;
    private FraudDetectionService fraudDetectionService;
    private TransactionService transactionService;
    private UserService userService;
    private ReportService reportService;
    private ModelTrainer modelTrainer;

    @Override
    public void init() throws Exception {
        logger.info("Initializing {} version {}", APP_TITLE, APP_VERSION);

        try {
            // Initialize configurations
            initializeConfigurations();

            // Initialize core services
            initializeServices();

            // Validate system requirements
            validateSystemRequirements();

            // Setup application-wide error handling
            setupErrorHandling();

            logger.info("Application initialization completed successfully");

        } catch (Exception e) {
            logger.error("Fatal error during application initialization", e);
            throw e;
        }
    }

    @Override
    public void start(Stage primaryStage) throws Exception {
        this.primaryStage = primaryStage;

        try {
            // Configure main window
            configurePrimaryStage();

            // Load and display login screen
            loadLoginScreen();

            // Setup application lifecycle handlers
            setupLifecycleHandlers();

            // Show the main window
            primaryStage.show();

            // Post-startup tasks
            performPostStartupTasks();

            logger.info("Application started successfully");

        } catch (Exception e) {
            logger.error("Error starting application", e);
            showFatalErrorDialog("خطای راه‌اندازی", "خطا در راه‌اندازی برنامه: " + e.getMessage());
            Platform.exit();
        }
    }

    @Override
    public void stop() throws Exception {
        logger.info("Shutting down application...");

        try {
            // Cleanup services in reverse order
            cleanupServices();

            // Close database connections
            if (databaseConfig != null) {
                databaseConfig.close();
            }

            logger.info("Application shutdown completed");

        } catch (Exception e) {
            logger.error("Error during application shutdown", e);
        }

        super.stop();
    }

    /**
     * Main method - entry point of the application
     */
    public static void main(String[] args) {
        // Set system properties for better performance and appearance
        System.setProperty("javafx.preloader", "com.frauddetection.SplashScreenPreloader");
        System.setProperty("prism.lcdtext", "false");
        System.setProperty("prism.text", "t2k");

        // Enable hardware acceleration if available
        System.setProperty("prism.forceGPU", "true");

        // Set application properties
        System.setProperty("app.name", APP_TITLE);
        System.setProperty("app.version", APP_VERSION);

        logger.info("Starting {} version {}", APP_TITLE, APP_VERSION);
        logger.info("Java version: {}", System.getProperty("java.version"));
        logger.info("JavaFX version: {}", System.getProperty("javafx.version"));
        logger.info("Operating System: {} {}",
                System.getProperty("os.name"), System.getProperty("os.version"));

        // Launch JavaFX application
        launch(args);
    }

    // Private initialization methods

    private void initializeConfigurations() {
        logger.debug("Initializing configurations...");

        // Initialize application configuration
        appConfig = AppConfig.getInstance();

        // Validate configuration
        if (!appConfig.validateConfiguration()) {
            throw new RuntimeException("Invalid application configuration");
        }

        // Initialize database configuration
        databaseConfig = DatabaseConfig.getInstance();

        logger.debug("Configurations initialized successfully");
    }

    private void initializeServices() {
        logger.debug("Initializing services...");

        // Initialize core services
        databaseService = DatabaseService.getInstance();
        authService = AuthService.getInstance();
        userService = UserService.getInstance();
        transactionService = TransactionService.getInstance();
        fraudDetectionService = FraudDetectionService.getInstance();
        reportService = ReportService.getInstance();
        modelTrainer = ModelTrainer.getInstance();

        // Setup service relationships and dependencies
        setupServiceDependencies();

        logger.debug("Services initialized successfully");
    }

    private void setupServiceDependencies() {
        // Setup database health monitoring
        databaseService.addHealthListener((oldHealth, newHealth) -> {
            if (newHealth.getStatus() == DatabaseService.DatabaseHealth.Status.CRITICAL) {
                Platform.runLater(() -> {
                    showWarningDialog("هشدار سیستم", "اتصال به پایگاه داده با مشکل مواجه شده است.");
                });
            }
        });

        // Schedule periodic model retraining
        modelTrainer.schedulePeriodicTraining(24); // Every 24 hours
    }

    private void validateSystemRequirements() {
        logger.debug("Validating system requirements...");

        // Check Java version
        String javaVersion = System.getProperty("java.version");
        if (!isJavaVersionSupported(javaVersion)) {
            throw new RuntimeException("Unsupported Java version: " + javaVersion +
                    ". Minimum required: Java 17");
        }

        // Check available memory
        long maxMemory = Runtime.getRuntime().maxMemory();
        long requiredMemory = 512 * 1024 * 1024; // 512 MB
        if (maxMemory < requiredMemory) {
            logger.warn("Low memory detected: {} MB available, {} MB recommended",
                    maxMemory / (1024 * 1024), requiredMemory / (1024 * 1024));
        }

        // Test database connection
        if (!databaseService.testConnection()) {
            throw new RuntimeException("Cannot connect to database");
        }

        logger.debug("System requirements validation passed");
    }

    private boolean isJavaVersionSupported(String version) {
        // Extract major version number
        try {
            String[] parts = version.split("\\.");
            int majorVersion = Integer.parseInt(parts[0]);
            return majorVersion >= 17;
        } catch (Exception e) {
            logger.warn("Could not parse Java version: {}", version);
            return false;
        }
    }

    private void setupErrorHandling() {
        // Global exception handler for JavaFX threads
        Thread.setDefaultUncaughtExceptionHandler((thread, exception) -> {
            logger.error("Uncaught exception in thread {}: {}", thread.getName(), exception.getMessage(), exception);

            Platform.runLater(() -> {
                showErrorDialog("خطای غیرمنتظره",
                        "خطای غیرمنتظره‌ای رخ داده است. لطفا برنامه را مجدداً راه‌اندازی کنید.");
            });
        });
    }

    private void configurePrimaryStage() {
        primaryStage.setTitle(APP_TITLE + " - " + APP_VERSION);
        primaryStage.setMinWidth(1024);
        primaryStage.setMinHeight(768);
        primaryStage.setMaximized(appConfig.getBooleanProperty("app.startMaximized", true));

        // Set application icon
        try {
            Image icon = new Image(Objects.requireNonNull(getClass().getResourceAsStream(APP_ICON_PATH)));
            primaryStage.getIcons().add(icon);
        } catch (Exception e) {
            logger.warn("Could not load application icon: {}", APP_ICON_PATH);
        }

        // Center on screen
        primaryStage.centerOnScreen();
    }

    private void loadLoginScreen() throws IOException {
        logger.debug("Loading login screen...");

        FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/login.fxml"));
        Parent loginRoot = loader.load();

        // Get login controller for later cleanup
        LoginController loginController = loader.getController();

        // Create scene with CSS styling
        Scene loginScene = new Scene(loginRoot);
        loginScene.getStylesheets().add(Objects.requireNonNull(
                getClass().getResource("/css/styles.css")).toExternalForm());

        primaryStage.setScene(loginScene);

        logger.debug("Login screen loaded successfully");
    }

    private void setupLifecycleHandlers() {
        // Handle window close request
        primaryStage.setOnCloseRequest(event -> {
            logger.debug("Application close requested");

            // Show confirmation dialog
            Alert confirmation = new Alert(Alert.AlertType.CONFIRMATION);
            confirmation.setTitle("تایید خروج");
            confirmation.setHeaderText("خروج از برنامه");
            confirmation.setContentText("آیا مطمئن هستید که می‌خواهید از برنامه خارج شوید؟");

            confirmation.showAndWait().ifPresent(response -> {
                if (response == javafx.scene.control.ButtonType.OK) {
                    logger.info("User confirmed application exit");
                    Platform.exit();
                } else {
                    event.consume(); // Cancel close request
                }
            });
        });

        // Handle application focus changes
        primaryStage.focusedProperty().addListener((observable, oldValue, newValue) -> {
            if (newValue) {
                logger.debug("Application gained focus");
            } else {
                logger.debug("Application lost focus");
            }
        });
    }

    private void performPostStartupTasks() {
        // Run background tasks after UI is loaded
        Platform.runLater(() -> {
            // Update fraud detection model in background
            fraudDetectionService.updateModel();

            // Clean old data
            try {
                databaseService.cleanOldData(90); // Clean data older than 90 days
            } catch (Exception e) {
                logger.warn("Failed to clean old data", e);
            }

            // Log successful startup
            logger.info("Post-startup tasks completed");
        });
    }

    private void cleanupServices() {
        logger.debug("Cleaning up services...");

        try {
            if (modelTrainer != null) {
                modelTrainer.shutdown();
            }
        } catch (Exception e) {
            logger.warn("Error shutting down model trainer", e);
        }

        try {
            if (fraudDetectionService != null) {
                fraudDetectionService.shutdown();
            }
        } catch (Exception e) {
            logger.warn("Error shutting down fraud detection service", e);
        }

        try {
            if (databaseService != null) {
                databaseService.shutdown();
            }
        } catch (Exception e) {
            logger.warn("Error shutting down database service", e);
        }

        // Clean up application configuration
        try {
            if (appConfig != null) {
                appConfig.shutdown();
            }
        } catch (Exception e) {
            logger.warn("Error shutting down app config", e);
        }

        logger.debug("Service cleanup completed");
    }

    // Utility methods for dialogs

    private void showErrorDialog(String title, String message) {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }

    private void showWarningDialog(String title, String message) {
        Alert alert = new Alert(Alert.AlertType.WARNING);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }

    private void showFatalErrorDialog(String title, String message) {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle(title);
        alert.setHeaderText("خطای جدی");
        alert.setContentText(message + "\n\nبرنامه بسته خواهد شد.");
        alert.showAndWait();
    }

    // Static utility methods

    /**
     * Get application version
     */
    public static String getVersion() {
        return APP_VERSION;
    }

    /**
     * Get application title
     */
    public static String getTitle() {
        return APP_TITLE;
    }

    /**
     * Check if application is in debug mode
     */
    public static boolean isDebugMode() {
        return AppConfig.getInstance().isDebugMode();
    }
}