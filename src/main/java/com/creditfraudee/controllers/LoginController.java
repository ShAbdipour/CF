package com.creditfraudee.controllers;

import com.creditfraudee.config.AppConfig;
import com.creditfraudee.models.ActivityLog;
import com.creditfraudee.models.User;
import com.creditfraudee.utils.EncryptionUtil;
import com.creditfraudee.services.AuthService;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.fxml.Initializable;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.image.ImageView;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.URL;
import java.time.LocalDateTime;
import java.util.ResourceBundle;

public class LoginController implements Initializable {
    private static final Logger logger = LoggerFactory.getLogger(LoginController.class);

    @FXML
    private VBox rootContainer;

    @FXML
    private TextField usernameField;

    @FXML
    private PasswordField passwordField;

    @FXML
    private Button loginButton;

    @FXML
    private CheckBox rememberMeCheckBox;

    @FXML
    private Label errorLabel;

    @FXML
    private ProgressIndicator loadingIndicator;

    @FXML
    private ImageView logoImageView;

    @FXML
    private Label appVersionLabel;

    @FXML
    private ComboBox<String> languageComboBox;

    @FXML
    private CheckBox showPasswordCheckBox;

    @FXML
    private TextField passwordVisibleField;

    private AuthService authService;
    private AppConfig appConfig;
    private int loginAttempts = 0;
    private LocalDateTime lastFailedAttempt;

    @Override
    public void initialize(URL url, ResourceBundle resourceBundle) {
        setupServices();
        setupUI();
        setupEventHandlers();
        setupLanguage();
        loadRememberedCredentials();
    }

    private void setupServices() {
        authService = AuthService.getInstance();
        appConfig = AppConfig.getInstance();
    }

    private void setupUI() {
        // Hide loading indicator initially
        loadingIndicator.setVisible(false);
        errorLabel.setText("");

        // Set app version
        appVersionLabel.setText("نسخه " + appConfig.getAppVersion());

        // Setup password visibility toggle
        passwordVisibleField.setVisible(false);
        passwordVisibleField.textProperty().bindBidirectional(passwordField.textProperty());

        // Setup language combo box
        languageComboBox.getItems().addAll("فارسی", "English");
        languageComboBox.setValue("فارسی");
    }

    private void setupEventHandlers() {
        // Login button action
        loginButton.setOnAction(event -> handleLogin());

        // Enter key press on password field
        passwordField.setOnAction(event -> handleLogin());
        usernameField.setOnAction(event -> passwordField.requestFocus());

        // Show/hide password toggle
        showPasswordCheckBox.setOnAction(event -> togglePasswordVisibility());

        // Language change
        languageComboBox.setOnAction(event -> handleLanguageChange());

        // Disable login button when fields are empty
        loginButton.disableProperty().bind(
                usernameField.textProperty().isEmpty()
                        .or(passwordField.textProperty().isEmpty())
        );
    }

    private void setupLanguage() {
        String currentLanguage = appConfig.getDefaultLanguage();
        if ("en".equals(currentLanguage)) {
            languageComboBox.setValue("English");
            updateUILanguage(false);
        } else {
            languageComboBox.setValue("فارسی");
            updateUILanguage(true);
        }
    }

    private void updateUILanguage(boolean isPersian) {
        if (isPersian) {
            usernameField.setPromptText("نام کاربری");
            passwordField.setPromptText("رمز عبور");
            loginButton.setText("ورود");
            rememberMeCheckBox.setText("مرا به خاطر بسپار");
            showPasswordCheckBox.setText("نمایش رمز عبور");
        } else {
            usernameField.setPromptText("Username");
            passwordField.setPromptText("Password");
            loginButton.setText("Login");
            rememberMeCheckBox.setText("Remember me");
            showPasswordCheckBox.setText("Show password");
        }
    }

    private void loadRememberedCredentials() {
        // Load saved credentials if remember me was checked
        String savedUsername = appConfig.getProperty("saved.username", "");
        String savedPassword = appConfig.getProperty("saved.password", "");

        if (!savedUsername.isEmpty()) {
            usernameField.setText(savedUsername);
            rememberMeCheckBox.setSelected(true);

            if (!savedPassword.isEmpty()) {
                try {
                    String decryptedPassword = EncryptionUtil.getInstance().decrypt(savedPassword);
                    passwordField.setText(decryptedPassword);
                } catch (Exception e) {
                    logger.warn("Failed to decrypt saved password", e);
                }
            }
        }
    }

    @FXML
    private void handleLogin() {
        if (isRateLimited()) {
            showError("تعداد تلاش‌های ناموفق زیاد است. لطفا کمی صبر کنید.");
            return;
        }

        String username = usernameField.getText().trim();
        String password = passwordField.getText();

        if (username.isEmpty() || password.isEmpty()) {
            showError("لطفا نام کاربری و رمز عبور را وارد کنید.");
            return;
        }

        // Show loading
        setLoading(true);
        errorLabel.setText("");

        // Create background task for authentication
        Task<User> loginTask = new Task<User>() {
            @Override
            protected User call() throws Exception {
                return authService.authenticate(username, password);
            }

            @Override
            protected void succeeded() {
                Platform.runLater(() -> {
                    try {
                        User user = getValue();
                        handleLoginSuccess(user);
                    } catch (Exception e) {
                        logger.error("Error in login success handler", e);
                        showError("خطا در ورود به سیستم.");
                    } finally {
                        setLoading(false);
                    }
                });
            }

            @Override
            protected void failed() {
                Platform.runLater(() -> {
                    setLoading(false);
                    handleLoginFailure(getException());
                });
            }
        };

        Thread loginThread = new Thread(loginTask);
        loginThread.setDaemon(true);
        loginThread.start();
    }

    private void handleLoginSuccess(User user) {
        if (user == null) {
            handleLoginFailure(new Exception("Invalid credentials"));
            return;
        }

        // Log successful login
        ActivityLog loginLog = new ActivityLog();
        loginLog.setUserId(user.getId());
        loginLog.setUsername(user.getUsername());
        loginLog.setAction("LOGIN");
        loginLog.setDetails("Successful login");
        loginLog.setLevel(ActivityLog.LogLevel.INFO);
        loginLog.setSuccessful(true);

        // Save credentials if remember me is checked
        if (rememberMeCheckBox.isSelected()) {
            saveCredentials();
        } else {
            clearSavedCredentials();
        }

        // Update last login time
        user.setLastLogin(LocalDateTime.now());

        // Reset login attempts
        loginAttempts = 0;
        lastFailedAttempt = null;

        // Navigate to dashboard
        navigateToDashboard(user);
    }

    private void handleLoginFailure(Throwable exception) {
        loginAttempts++;
        lastFailedAttempt = LocalDateTime.now();

        logger.warn("Login failed for user: {} (Attempt: {})",
                usernameField.getText(), loginAttempts, exception);

        // Log failed login attempt
        ActivityLog failedLog = new ActivityLog();
        failedLog.setUsername(usernameField.getText());
        failedLog.setAction("LOGIN");
        failedLog.setDetails("Failed login attempt: " + exception.getMessage());
        failedLog.setLevel(ActivityLog.LogLevel.WARNING);
        failedLog.setSuccessful(false);
        failedLog.setErrorMessage(exception.getMessage());

        if (loginAttempts >= appConfig.getMaxLoginAttempts()) {
            showError("تعداد تلاش‌های ناموفق بیش از حد مجاز. دسترسی موقتاً محدود شد.");
        } else {
            int remainingAttempts = appConfig.getMaxLoginAttempts() - loginAttempts;
            showError(String.format("نام کاربری یا رمز عبور اشتباه است. %d تلاش باقی‌مانده.",
                    remainingAttempts));
        }
    }

    private boolean isRateLimited() {
        if (lastFailedAttempt == null) {
            return false;
        }

        if (loginAttempts >= appConfig.getMaxLoginAttempts()) {
            // Check if lockout period has passed (15 minutes)
            return lastFailedAttempt.plusMinutes(15).isAfter(LocalDateTime.now());
        }

        return false;
    }

    private void saveCredentials() {
        String username = usernameField.getText().trim();
        String password = passwordField.getText();

        appConfig.setProperty("saved.username", username);

        if (!password.isEmpty()) {
            String encryptedPassword = EncryptionUtil.getInstance().encrypt(password);
            appConfig.setProperty("saved.password", encryptedPassword);
        }
    }

    private void clearSavedCredentials() {
        appConfig.setProperty("saved.username", "");
        appConfig.setProperty("saved.password", "");
    }

    private void navigateToDashboard(User user) {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/dashboard.fxml"));
            Parent dashboardRoot = loader.load();

            // Pass user data to dashboard controller
            DashboardController dashboardController = loader.getController();
            dashboardController.setCurrentUser(user);

            Scene dashboardScene = new Scene(dashboardRoot);
            dashboardScene.getStylesheets().add(getClass().getResource("/css/styles.css").toExternalForm());

            Stage currentStage = (Stage) loginButton.getScene().getWindow();
            currentStage.setScene(dashboardScene);
            currentStage.setTitle("سیستم تشخیص تقلب اعتباری - داشبورد");
            currentStage.centerOnScreen();

            logger.info("Successfully navigated to dashboard for user: {}", user.getUsername());

        } catch (IOException e) {
            logger.error("Error loading dashboard", e);
            showError("خطا در بارگذاری داشبورد.");
        }
    }

    private void togglePasswordVisibility() {
        if (showPasswordCheckBox.isSelected()) {
            passwordVisibleField.setVisible(true);
            passwordField.setVisible(false);
            passwordVisibleField.requestFocus();
        } else {
            passwordVisibleField.setVisible(false);
            passwordField.setVisible(true);
            passwordField.requestFocus();
        }
    }

    private void handleLanguageChange() {
        String selectedLanguage = languageComboBox.getValue();
        boolean isPersian = "فارسی".equals(selectedLanguage);

        String languageCode = isPersian ? "fa" : "en";
        appConfig.setDefaultLanguage(languageCode);

        updateUILanguage(isPersian);
    }

    private void setLoading(boolean loading) {
        loadingIndicator.setVisible(loading);
        loginButton.setDisable(loading);
        usernameField.setDisable(loading);
        passwordField.setDisable(loading);
        passwordVisibleField.setDisable(loading);
    }

    private void showError(String message) {
        errorLabel.setText(message);
        errorLabel.setStyle("-fx-text-fill: red;");

        // Auto-hide error after 5 seconds
        Platform.runLater(() -> {
            Thread hideErrorThread = new Thread(() -> {
                try {
                    Thread.sleep(5000);
                    Platform.runLater(() -> errorLabel.setText(""));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
            hideErrorThread.setDaemon(true);
            hideErrorThread.start();
        });
    }

    @FXML
    private void handleForgotPassword() {
        showInfo("برای بازیابی رمز عبور با مدیر سیستم تماس بگیرید.");
    }

    @FXML
    private void handleCreateAccount() {
        showInfo("برای ایجاد حساب کاربری جدید با مدیر سیستم تماس بگیرید.");
    }

    private void showInfo(String message) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle("اطلاعات");
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }

    // Method to be called on application shutdown
    public void shutdown() {
        if (authService != null) {
            // Clean up any resources
        }
    }
}
