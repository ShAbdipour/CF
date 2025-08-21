package com.creditfraudee.controllers;

import com.creditfraudee.models.User;
import com.creditfraudee.services.DatabaseService;
import com.creditfraudee.services.TransactionService;
import com.creditfraudee.services.UserService;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.fxml.Initializable;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.chart.*;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.util.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URL;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.CompletableFuture;

public class DashboardController implements Initializable {
    private static final Logger logger = LoggerFactory.getLogger(DashboardController.class);

    // Header components
    @FXML private Label welcomeLabel;
    @FXML private Label currentTimeLabel;
    @FXML private Button logoutButton;
    @FXML private Button settingsButton;
    @FXML private Label userRoleLabel;
    @FXML private Label systemStatusLabel;

    // Navigation menu
    @FXML private VBox navigationMenu;
    @FXML private Button dashboardNavButton;
    @FXML private Button transactionsNavButton;
    @FXML private Button usersNavButton;
    @FXML private Button reportsNavButton;
    @FXML private Button settingsNavButton;

    // Statistics cards
    @FXML private GridPane statsGrid;
    @FXML private Label totalTransactionsLabel;
    @FXML private Label fraudTransactionsLabel;
    @FXML private Label fraudPercentageLabel;
    @FXML private Label totalAmountLabel;
    @FXML private Label suspiciousTransactionsLabel;
    @FXML private Label activeUsersLabel;
    @FXML private Label systemUptimeLabel;
    @FXML private Label avgResponseTimeLabel;

    // Charts
    @FXML private LineChart<String, Number> fraudTrendChart;
    @FXML private PieChart fraudDistributionChart;
    @FXML private BarChart<String, Number> transactionVolumeChart;
    @FXML private AreaChart<String, Number> amountTrendChart;

    // Recent activities
    @FXML private TableView<TransactionSummary> recentTransactionsTable;
    @FXML private TableColumn<TransactionSummary, String> transactionIdColumn;
    @FXML private TableColumn<TransactionSummary, String> customerColumn;
    @FXML private TableColumn<TransactionSummary, BigDecimal> amountColumn;
    @FXML private TableColumn<TransactionSummary, String> statusColumn;
    @FXML private TableColumn<TransactionSummary, LocalDateTime> timeColumn;

    // Alerts and notifications
    @FXML private ListView<String> alertsListView;
    @FXML private Label alertCountLabel;
    @FXML private Button viewAllAlertsButton;

    // Loading and refresh
    @FXML private ProgressIndicator loadingIndicator;
    @FXML private Button refreshButton;
    @FXML private Label lastUpdatedLabel;

    private User currentUser;
    private TransactionService transactionService;
    private UserService userService;
    private DatabaseService databaseService;
    private Timeline clockTimeline;
    private Timeline refreshTimeline;
    private Map<String, Object> dashboardData;

    @Override
    public void initialize(URL url, ResourceBundle resourceBundle) {
        setupServices();
        setupUI();
        setupEventHandlers();
        setupCharts();
        setupTable();
        startClockTimer();
        startAutoRefresh();
    }

    private void setupServices() {
        transactionService = TransactionService.getInstance();
        userService = UserService.getInstance();
        databaseService = DatabaseService.getInstance();
        dashboardData = new HashMap<>();
    }

    private void setupUI() {
        loadingIndicator.setVisible(false);
        systemStatusLabel.setText("آنلاین");
        systemStatusLabel.setStyle("-fx-text-fill: green;");

        // Set initial navigation state
        dashboardNavButton.getStyleClass().add("nav-active");
    }

    private void setupEventHandlers() {
        refreshButton.setOnAction(e -> refreshDashboard());
        logoutButton.setOnAction(e -> handleLogout());
        settingsButton.setOnAction(e -> openSettings());

        // Navigation handlers
        transactionsNavButton.setOnAction(e -> navigateToTransactions());
        usersNavButton.setOnAction(e -> navigateToUserManagement());
        reportsNavButton.setOnAction(e -> navigateToReports());
        settingsNavButton.setOnAction(e -> openSettings());

        viewAllAlertsButton.setOnAction(e -> viewAllAlerts());
    }

    private void setupCharts() {
        // Fraud trend chart
        fraudTrendChart.setTitle("روند تقلبها");
        fraudTrendChart.setCreateSymbols(false);
        fraudTrendChart.setLegendVisible(false);

        // Fraud distribution pie chart
        fraudDistributionChart.setTitle("توزیع انواع تقلب");
        fraudDistributionChart.setLegendVisible(true);

        // Transaction volume bar chart
        transactionVolumeChart.setTitle("حجم تراکنش‌ها");
        transactionVolumeChart.setLegendVisible(false);

        // Amount trend area chart
        amountTrendChart.setTitle("روند مبالغ");
        amountTrendChart.setCreateSymbols(false);
        amountTrendChart.setLegendVisible(false);
    }

    private void setupTable() {
        transactionIdColumn.setCellValueFactory(data ->
                new javafx.beans.property.SimpleStringProperty(data.getValue().transactionId()));
        customerColumn.setCellValueFactory(data ->
                new javafx.beans.property.SimpleStringProperty(data.getValue().customerName()));
        amountColumn.setCellValueFactory(data ->
                new javafx.beans.property.SimpleObjectProperty<>(data.getValue().amount()));
        statusColumn.setCellValueFactory(data ->
                new javafx.beans.property.SimpleStringProperty(data.getValue().status()));
        timeColumn.setCellValueFactory(data ->
                new javafx.beans.property.SimpleObjectProperty<>(data.getValue().transactionTime()));

        // Format amount column
        amountColumn.setCellFactory(column -> new TableCell<TransactionSummary, BigDecimal>() {
            @Override
            protected void updateItem(BigDecimal item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                } else {
                    setText(String.format("%,.0f ریال", item.doubleValue()));
                }
            }
        });

        // Format time column
        timeColumn.setCellFactory(column -> new TableCell<TransactionSummary, LocalDateTime>() {
            @Override
            protected void updateItem(LocalDateTime item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                } else {
                    setText(item.format(DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm")));
                }
            }
        });

        // Color code status
        statusColumn.setCellFactory(column -> new TableCell<TransactionSummary, String>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setStyle("");
                } else {
                    setText(item);
                    switch (item.toLowerCase()) {
                        case "fraud_suspected", "مشکوک به تقلب" ->
                                setStyle("-fx-text-fill: red; -fx-font-weight: bold;");
                        case "approved", "تایید شده" ->
                                setStyle("-fx-text-fill: green;");
                        case "pending", "در انتظار" ->
                                setStyle("-fx-text-fill: orange;");
                        default -> setStyle("");
                    }
                }
            }
        });
    }

    private void startClockTimer() {
        clockTimeline = new Timeline(new KeyFrame(Duration.seconds(1), e -> updateClock()));
        clockTimeline.setCycleCount(Animation.INDEFINITE);
        clockTimeline.play();
    }

    private void startAutoRefresh() {
        // Auto-refresh every 30 seconds
        refreshTimeline = new Timeline(new KeyFrame(Duration.seconds(30), e -> refreshDashboard()));
        refreshTimeline.setCycleCount(Animation.INDEFINITE);
        refreshTimeline.play();
    }

    private void updateClock() {
        LocalDateTime now = LocalDateTime.now();
        currentTimeLabel.setText(now.format(DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm:ss")));
    }

    public void setCurrentUser(User user) {
        this.currentUser = user;
        Platform.runLater(() -> {
            welcomeLabel.setText("خوش آمدید، " + user.getFullName());
            userRoleLabel.setText(user.getRole().getPersianName());
            setupUserPermissions();
            loadDashboardData();
        });
    }

    private void setupUserPermissions() {
        // Hide/show navigation based on user role
        boolean canViewUsers = currentUser.hasPermission("VIEW_USERS");
        boolean canViewReports = currentUser.hasPermission("GENERATE_REPORTS");

        usersNavButton.setVisible(canViewUsers);
        usersNavButton.setManaged(canViewUsers);

        reportsNavButton.setVisible(canViewReports);
        reportsNavButton.setManaged(canViewReports);
    }

    private void loadDashboardData() {
        setLoading(true);

        Task<Void> loadTask = new Task<Void>() {
            @Override
            protected Void call() throws Exception {
                // Load all dashboard data in parallel
                List<CompletableFuture<Void>> futures = Arrays.asList(
                        CompletableFuture.runAsync(this::loadStatistics),
                        CompletableFuture.runAsync(this::loadChartData),
                        CompletableFuture.runAsync(this::loadRecentTransactions),
                        CompletableFuture.runAsync(this::loadAlerts)
                );

                CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();
                return null;
            }

            private void loadStatistics() {
                try {
                    // Get transaction statistics
                    TransactionService.SearchCriteria criteria = new TransactionService.SearchCriteria();
                    long totalTx = transactionService.getTotalTransactionCount(criteria);
                    long fraudTx = transactionService.getFraudTransactionCount(criteria);
                    long suspiciousTx = transactionService.getSuspiciousTransactionCount(criteria);
                    BigDecimal totalAmount = transactionService.getTotalTransactionAmount(criteria);
                    long activeUsers = userService.getActiveUserCount();

                    Platform.runLater(() -> {
                        totalTransactionsLabel.setText(String.format("%,d", totalTx));
                        fraudTransactionsLabel.setText(String.format("%,d", fraudTx));
                        suspiciousTransactionsLabel.setText(String.format("%,d", suspiciousTx));
                        totalAmountLabel.setText(String.format("%,.0f ریال", totalAmount.doubleValue()));
                        activeUsersLabel.setText(String.format("%,d", activeUsers));

                        double fraudPercentage = totalTx > 0 ? (double) fraudTx / totalTx * 100 : 0;
                        fraudPercentageLabel.setText(String.format("%.2f%%", fraudPercentage));
                    });
                } catch (Exception e) {
                    logger.error("Error loading statistics", e);
                }
            }

            private void loadChartData() {
                try {
                    Platform.runLater(() -> {
                        loadFraudTrendChart();
                        loadFraudDistributionChart();
                        loadTransactionVolumeChart();
                        loadAmountTrendChart();
                    });
                } catch (Exception e) {
                    logger.error("Error loading chart data", e);
                }
            }

            private void loadRecentTransactions() {
                try {
                    List<TransactionSummary> recentTx = transactionService.getRecentTransactions(10);
                    Platform.runLater(() -> {
                        recentTransactionsTable.getItems().clear();
                        recentTransactionsTable.getItems().addAll(recentTx);
                    });
                } catch (Exception e) {
                    logger.error("Error loading recent transactions", e);
                }
            }

            private void loadAlerts() {
                try {
                    List<String> alerts = transactionService.getActiveAlerts();
                    Platform.runLater(() -> {
                        alertsListView.getItems().clear();
                        alertsListView.getItems().addAll(alerts);
                        alertCountLabel.setText(String.valueOf(alerts.size()));
                    });
                } catch (Exception e) {
                    logger.error("Error loading alerts", e);
                }
            }

            @Override
            protected void succeeded() {
                Platform.runLater(() -> {
                    setLoading(false);
                    lastUpdatedLabel.setText("آخرین بروزرسانی: " +
                            LocalDateTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss")));
                });
            }

            @Override
            protected void failed() {
                Platform.runLater(() -> {
                    setLoading(false);
                    showError("خطا در بارگذاری داده‌ها");
                });
            }
        };

        Thread loadThread = new Thread(loadTask);
        loadThread.setDaemon(true);
        loadThread.start();
    }

    private void loadFraudTrendChart() {
        XYChart.Series<String, Number> series = new XYChart.Series<>();
        series.setName("تقلبها");
        try {
            Map<String, Integer> fraudTrend = transactionService.getFraudTrendData(7);
            for (Map.Entry<String, Integer> entry : fraudTrend.entrySet()) {
                series.getData().add(new XYChart.Data<>(entry.getKey(), entry.getValue()));
            }

            fraudTrendChart.getData().clear();
            fraudTrendChart.getData().add(series);
        } catch (SQLException e) {
            logger.error("Error loading fraud trend chart", e);
        }
    }

    private void loadFraudDistributionChart() {
        fraudDistributionChart.getData().clear();
        try {
            Map<String, Integer> distribution = transactionService.getFraudDistribution();
            for (Map.Entry<String, Integer> entry : distribution.entrySet()) {
                PieChart.Data slice = new PieChart.Data(entry.getKey(), entry.getValue());
                fraudDistributionChart.getData().add(slice);
            }
        } catch (SQLException e) {
            logger.error("Error loading fraud distribution chart", e);
        }
    }

    private void loadTransactionVolumeChart() {
        XYChart.Series<String, Number> series = new XYChart.Series<>();
        series.setName("تراکنش‌ها");
        try {
            Map<String, Integer> volumeData = transactionService.getTransactionVolumeData(7);
            for (Map.Entry<String, Integer> entry : volumeData.entrySet()) {
                series.getData().add(new XYChart.Data<>(entry.getKey(), entry.getValue()));
            }
            transactionVolumeChart.getData().clear();
            transactionVolumeChart.getData().add(series);
        } catch (SQLException e) {
            logger.error("Error loading transaction volume chart", e);
        }
    }
    private void loadAmountTrendChart() {
        XYChart.Series<String, Number> series = new XYChart.Series<>();
        series.setName("مبالغ");
        try {
            Map<String, BigDecimal> amountData = transactionService.getAmountTrendData(7);
            for (Map.Entry<String, BigDecimal> entry : amountData.entrySet()) {
                series.getData().add(new XYChart.Data<>(entry.getKey(), entry.getValue().doubleValue()));
            }
            amountTrendChart.getData().clear();
            amountTrendChart.getData().add(series);
        } catch (SQLException e) {
            logger.error("Error loading amount trend chart", e);
        }
    }


    @FXML
    private void refreshDashboard() {
        loadDashboardData();
    }

    @FXML
    private void handleLogout() {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.setTitle("خروج");
        alert.setHeaderText("خروج از سیستم");
        alert.setContentText("آیا مطمئن هستید که می‌خواهید خارج شوید؟");

        alert.showAndWait().ifPresent(response -> {
            if (response == ButtonType.OK) {
                performLogout();
            }
        });
    }

    private void performLogout() {
        try {
            // Stop timelines
            if (clockTimeline != null) {
                clockTimeline.stop();
            }
            if (refreshTimeline != null) {
                refreshTimeline.stop();
            }

            // Navigate back toLogin
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/login.fxml"));
            Parent loginRoot = loader.load();

            Scene loginScene = new Scene(loginRoot);
            loginScene.getStylesheets().add(getClass().getResource("/css/styles.css").toExternalForm());

            Stage currentStage = (Stage) logoutButton.getScene().getWindow();
            currentStage.setScene(loginScene);
            currentStage.setTitle("سیستم تشخیص تقلب اعتباری - ورود");
            currentStage.centerOnScreen();

            logger.info("User {} logged out successfully", currentUser.getUsername());

        } catch (IOException e) {
            logger.error("Error during logout", e);
            showError("خطا در خروج از سیستم");
        }
    }

    private void navigateToTransactions() {
        navigateToPage("/fxml/transaction.fxml", "مدیریت تراکنش‌ها", transactionsNavButton);
    }

    private void navigateToUserManagement() {
        if (!currentUser.hasPermission("VIEW_USERS")) {
            showError("شما دسترسی لازم برای مشاهده این بخش را ندارید.");
            return;
        }
        navigateToPage("/fxml/user-management.fxml", "مدیریت کاربران", usersNavButton);
    }

    private void navigateToReports() {
        if (!currentUser.hasPermission("GENERATE_REPORTS")) {
            showError("شما دسترسی لازم برای مشاهده گزارش‌ها را ندارید.");
            return;
        }
        navigateToPage("/fxml/reports.fxml", "گزارش‌ها", reportsNavButton);
    }

    private void navigateToPage(String fxmlPath, String title, Button activeButton) {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource(fxmlPath));
            Parent pageRoot = loader.load();

            // Pass current user to the controller if it has the method
            Object controller = loader.getController();
            if (controller instanceof UserAware) {
                ((UserAware) controller).setCurrentUser(currentUser);
            }

            Scene pageScene = new Scene(pageRoot);
            pageScene.getStylesheets().add(getClass().getResource("/css/styles.css").toExternalForm());

            Stage currentStage = (Stage) logoutButton.getScene().getWindow();
            currentStage.setScene(pageScene);
            currentStage.setTitle("سیستم تشخیص تقلب اعتباری - " + title);

            logger.info("Navigated to: {}", title);

        } catch (IOException e) {
            logger.error("Error navigating to page: {}", fxmlPath, e);
            showError("خطا در بارگذاری صفحه");
        }
    }

    private void openSettings() {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/settings.fxml"));
            Parent settingsRoot = loader.load();

            Stage settingsStage = new Stage();
            settingsStage.setTitle("تنظیمات");
            settingsStage.setScene(new Scene(settingsRoot));
            settingsStage.setResizable(false);
            settingsStage.initOwner(settingsButton.getScene().getWindow());
            settingsStage.showAndWait();

        } catch (IOException e) {
            logger.error("Error opening settings", e);
            showError("خطا در بارگذاری تنظیمات");
        }
    }

    private void viewAllAlerts() {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/alerts.fxml"));
            Parent alertsRoot = loader.load();

            Stage alertsStage = new Stage();
            alertsStage.setTitle("هشدارها و اعلانات");
            alertsStage.setScene(new Scene(alertsRoot));
            alertsStage.initOwner(viewAllAlertsButton.getScene().getWindow());
            alertsStage.show();

        } catch (IOException e) {
            logger.error("Error opening alerts window", e);
            showError("خطا در بارگذاری هشدارها");
        }
    }

    private void setLoading(boolean loading) {
        loadingIndicator.setVisible(loading);
        refreshButton.setDisable(loading);
    }

    private void showError(String message) {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle("خطا");
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }

    // Cleanup method
    public void shutdown() {
        if (clockTimeline != null) {
            clockTimeline.stop();
        }
        if (refreshTimeline != null) {
            refreshTimeline.stop();
        }
    }

    // Interface for controllers that need user data
    public interface UserAware {
        void setCurrentUser(User user);
    }

    // Record for transaction summary display
    public record TransactionSummary(
            String transactionId,
            String customerName,
            BigDecimal amount,
            String status,
            LocalDateTime transactionTime
    ) {}
}
