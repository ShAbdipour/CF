package com.creditfraudee.services;

import com.creditfraudee.config.AppConfig;
import com.creditfraudee.config.DatabaseConfig;
import com.creditfraudee.models.User;
import com.creditfraudee.models.ActivityLog;
import com.creditfraudee.utils.EncryptionUtil;
import com.creditfraudee.utils.JWTUtil;
import com.creditfraudee.utils.ValidationUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.*;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class AuthService {
    private static final Logger logger = LoggerFactory.getLogger(AuthService.class);
    private static AuthService instance;

    private final DatabaseConfig databaseConfig;
    private final EncryptionUtil encryptionUtil;
    private final JWTUtil jwtUtil;
    private final ValidationUtil validationUtil;
    private final AppConfig appConfig;

    // Session management
    private final Map<String, UserSession> activeSessions;
    private final Map<String, Integer> loginAttempts;
    private final Map<String, LocalDateTime> lastLoginAttempt;

    // Password policies
    private static final int MAX_LOGIN_ATTEMPTS = 5;
    private static final int LOCKOUT_DURATION_MINUTES = 15;
    private static final int SESSION_TIMEOUT_MINUTES = 60;
    private static final int PASSWORD_EXPIRY_DAYS = 90;

    private AuthService() {
        this.databaseConfig = DatabaseConfig.getInstance();
        this.encryptionUtil = EncryptionUtil.getInstance();
        this.jwtUtil = JWTUtil.getInstance();
        this.validationUtil = ValidationUtil.getInstance();
        this.appConfig = AppConfig.getInstance();

        this.activeSessions = new ConcurrentHashMap<>();
        this.loginAttempts = new ConcurrentHashMap<>();
        this.lastLoginAttempt = new ConcurrentHashMap<>();

        // Start session cleanup thread
        startSessionCleanup();
    }

    public static synchronized AuthService getInstance() {
        if (instance == null) {
            instance = new AuthService();
        }
        return instance;
    }

    /**
     * Authenticate user with username and password
     */
    public User authenticate(String username, String password) throws Exception {
        if (username == null || password == null || username.trim().isEmpty() || password.trim().isEmpty()) {
            throw new AuthenticationException("نام کاربری و رمز عبور الزامی است");
        }

        username = username.trim();

        // Check rate limiting
        if (isAccountLocked(username)) {
            throw new AuthenticationException("حساب موقتاً قفل شده است. لطفاً کمی صبر کنید");
        }

        try (Connection conn = databaseConfig.getConnection()) {
            // Find user by username
            User user = findUserByUsername(conn, username);
            if (user == null) {
                recordFailedLogin(username, "User not found");
                throw new AuthenticationException("نام کاربری یا رمز عبور اشتباه است");
            }

            // Check if user is active
            if (!user.isActive()) {
                recordFailedLogin(username, "User account disabled");
                throw new AuthenticationException("حساب کاربری غیرفعال است");
            }

            // Verify password
            if (!verifyPassword(password, user.getPassword())) {
                recordFailedLogin(username, "Invalid password");
                throw new AuthenticationException("نام کاربری یا رمز عبور اشتباه است");
            }

            // Update last login
            updateLastLogin(conn, user.getId());
            user.setLastLogin(LocalDateTime.now());

            // Clear failed attempts
            clearFailedAttempts(username);

            // Log successful authentication
            logActivity(user, "AUTHENTICATE", "Successful authentication", true);

            logger.info("User {} authenticated successfully", username);
            return user;

        } catch (SQLException e) {
            logger.error("Database error during authentication", e);
            throw new AuthenticationException("خطای داخلی سیستم");
        }
    }

    /**
     * Create new user session
     */
    public UserSession createSession(User user) {
        try {
            String sessionId = encryptionUtil.generateSecureToken(32);
            String accessToken = jwtUtil.generateToken(user);
            String refreshToken = jwtUtil.generateRefreshToken(user);

            UserSession session = new UserSession(
                    sessionId,
                    user.getId(),
                    user.getUsername(),
                    accessToken,
                    refreshToken,
                    LocalDateTime.now(),
                    LocalDateTime.now().plusMinutes(SESSION_TIMEOUT_MINUTES)
            );

            activeSessions.put(sessionId, session);

            logActivity(user, "SESSION_CREATE", "Session created: " + sessionId, true);

            return session;

        } catch (Exception e) {
            logger.error("Error creating session for user: {}", user.getUsername(), e);
            throw new RuntimeException("خطا در ایجاد جلسه کاری");
        }
    }

    /**
     * Validate session and return user
     */
    public User validateSession(String sessionId) throws Exception {
        UserSession session = activeSessions.get(sessionId);
        if (session == null) {
            throw new AuthenticationException("جلسه کاری معتبر نیست");
        }

        if (session.isExpired()) {
            activeSessions.remove(sessionId);
            throw new AuthenticationException("جلسه کاری منقضی شده");
        }

        // Extend session
        session.setExpiresAt(LocalDateTime.now().plusMinutes(SESSION_TIMEOUT_MINUTES));

        // Return user data
        try (Connection conn = databaseConfig.getConnection()) {
            return findUserById(conn, session.getUserId());
        }
    }

    /**
     * Validate JWT token
     */
    public User validateToken(String token) throws Exception {
        try {
            Long userId = jwtUtil.extractUserId(token);

            try (Connection conn = databaseConfig.getConnection()) {
                User user = findUserById(conn, userId);
                if (user == null || !user.isActive()) {
                    throw new AuthenticationException("کاربر معتبر نیست");
                }
                return user;
            }

        } catch (Exception e) {
            logger.warn("Token validation failed", e);
            throw new AuthenticationException("توکن معتبر نیست");
        }
    }

    /**
     * Refresh access token
     */
    public String refreshToken(String refreshToken) throws Exception {
        try {
            // Validate refresh token
            Long userId = jwtUtil.extractUserId(refreshToken);

            try (Connection conn = databaseConfig.getConnection()) {
                User user = findUserById(conn, userId);
                if (user == null || !user.isActive()) {
                    throw new AuthenticationException("کاربر معتبر نیست");
                }

                // Generate new access token
                String newAccessToken = jwtUtil.generateToken(user);

                logActivity(user, "TOKEN_REFRESH", "Access token refreshed", true);

                return newAccessToken;
            }

        } catch (Exception e) {
            logger.warn("Token refresh failed", e);
            throw new AuthenticationException("خطا در تازه‌سازی توکن");
        }
    }

    /**
     * Logout user and invalidate session
     */
    public void logout(String sessionId) {
        UserSession session = activeSessions.remove(sessionId);
        if (session != null) {
            try (Connection conn = databaseConfig.getConnection()) {
                User user = findUserById(conn, session.getUserId());
                if (user != null) {
                    logActivity(user, "LOGOUT", "Session terminated: " + sessionId, true);
                }
            } catch (Exception e) {
                logger.warn("Error logging logout activity", e);
            }
        }
    }

    /**
     * Change user password
     */
    public boolean changePassword(Long userId, String currentPassword, String newPassword) {
        try (Connection conn = databaseConfig.getConnection()) {
            // Find user
            User user = findUserById(conn, userId);
            if (user == null) {
                return false;
            }

            // Verify current password
            if (!verifyPassword(currentPassword, user.getPassword())) {
                logActivity(user, "CHANGE_PASSWORD", "Failed - incorrect current password", false);
                return false;
            }

            // Validate new password
            ValidationUtil.PasswordStrength strength = validationUtil.validatePasswordStrength(newPassword);
            if (!strength.isValid()) {
                logActivity(user, "CHANGE_PASSWORD", "Failed - weak password", false);
                return false;
            }

            // Hash new password
            String hashedPassword = encryptionUtil.hashPassword(newPassword);

            // Update password in database
            String sql = "UPDATE users SET password = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?";
            try (PreparedStatement stmt = conn.prepareStatement(sql)) {
                stmt.setString(1, hashedPassword);
                stmt.setLong(2, userId);

                int updated = stmt.executeUpdate();
                if (updated > 0) {
                    logActivity(user, "CHANGE_PASSWORD", "Password changed successfully", true);

                    // Invalidate all sessions for this user
                    invalidateUserSessions(userId);

                    return true;
                }
            }

        } catch (SQLException e) {
            logger.error("Database error during password change", e);
        }

        return false;
    }

    /**
     * Reset user password (admin function)
     */
    public boolean resetPassword(Long userId, String newPassword) {
        try (Connection conn = databaseConfig.getConnection()) {
            // Find user
            User user = findUserById(conn, userId);
            if (user == null) {
                return false;
            }

            // Validate new password
            ValidationUtil.PasswordStrength strength = validationUtil.validatePasswordStrength(newPassword);
            if (!strength.isValid()) {
                return false;
            }

            // Hash new password
            String hashedPassword = encryptionUtil.hashPassword(newPassword);

            // Update password in database
            String sql = "UPDATE users SET password = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?";
            try (PreparedStatement stmt = conn.prepareStatement(sql)) {
                stmt.setString(1, hashedPassword);
                stmt.setLong(2, userId);

                int updated = stmt.executeUpdate();
                if (updated > 0) {
                    logActivity(user, "RESET_PASSWORD", "Password reset by admin", true);

                    // Invalidate all sessions for this user
                    invalidateUserSessions(userId);

                    return true;
                }
            }

        } catch (SQLException e) {
            logger.error("Database error during password reset", e);
        }

        return false;
    }

    /**
     * Check if account is locked due to failed attempts
     */
    public boolean isAccountLocked(String username) {
        Integer attempts = loginAttempts.get(username);
        if (attempts == null || attempts < MAX_LOGIN_ATTEMPTS) {
            return false;
        }

        LocalDateTime lastAttempt = lastLoginAttempt.get(username);
        if (lastAttempt == null) {
            return false;
        }

        return lastAttempt.plusMinutes(LOCKOUT_DURATION_MINUTES).isAfter(LocalDateTime.now());
    }

    /**
     * Get active sessions count
     */
    public int getActiveSessionsCount() {
        cleanupExpiredSessions();
        return activeSessions.size();
    }

    /**
     * Get user's active sessions
     */
    public int getUserActiveSessionsCount(Long userId) {
        cleanupExpiredSessions();
        return (int) activeSessions.values().stream()
                .filter(session -> session.getUserId().equals(userId))
                .count();
    }

    /**
     * Invalidate all sessions for a user
     */
    public void invalidateUserSessions(Long userId) {
        activeSessions.entrySet().removeIf(entry -> entry.getValue().getUserId().equals(userId));
    }

    // Private helper methods

    private User findUserByUsername(Connection conn, String username) throws SQLException {
        String sql = "SELECT * FROM users WHERE username = ? AND active = TRUE";
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, username);

            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return mapUserFromResultSet(rs);
                }
            }
        }
        return null;
    }

    private User findUserById(Connection conn, Long userId) throws SQLException {
        String sql = "SELECT * FROM users WHERE id = ?";
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setLong(1, userId);

            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return mapUserFromResultSet(rs);
                }
            }
        }
        return null;
    }

    private User mapUserFromResultSet(ResultSet rs) throws SQLException {
        User user = new User();
        user.setId(rs.getLong("id"));
        user.setUsername(rs.getString("username"));
        user.setEmail(rs.getString("email"));
        user.setPassword(rs.getString("password"));
        user.setFirstName(rs.getString("first_name"));
        user.setLastName(rs.getString("last_name"));
        user.setRole(User.UserRole.valueOf(rs.getString("role")));
        user.setActive(rs.getBoolean("active"));
        user.setCreatedAt(rs.getTimestamp("created_at").toLocalDateTime());

        Timestamp lastLogin = rs.getTimestamp("last_login");
        if (lastLogin != null) {
            user.setLastLogin(lastLogin.toLocalDateTime());
        }

        user.setPhoneNumber(rs.getString("phone_number"));
        user.setDepartment(rs.getString("department"));
        user.setTwoFactorEnabled(rs.getBoolean("two_factor_enabled"));
        user.setProfileImagePath(rs.getString("profile_image_path"));

        return user;
    }

    private boolean verifyPassword(String plainPassword, String hashedPassword) {
        return encryptionUtil.verifyPassword(plainPassword, hashedPassword);
    }

    private void updateLastLogin(Connection conn, Long userId) throws SQLException {
        String sql = "UPDATE users SET last_login = CURRENT_TIMESTAMP WHERE id = ?";
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setLong(1, userId);
            stmt.executeUpdate();
        }
    }

    private void recordFailedLogin(String username, String reason) {
        int attempts = loginAttempts.getOrDefault(username, 0) + 1;
        loginAttempts.put(username, attempts);
        lastLoginAttempt.put(username, LocalDateTime.now());

        logger.warn("Failed login attempt #{} for user: {} - {}", attempts, username, reason);

        // Log to database
        try {
            ActivityLog log = new ActivityLog();
            log.setUsername(username);
            log.setAction("LOGIN_FAILED");
            log.setDetails(reason);
            log.setLevel(ActivityLog.LogLevel.WARNING);
            log.setSuccessful(false);
            log.setErrorMessage("Authentication failed");

            logActivityToDatabase(log);
        } catch (Exception e) {
            logger.error("Error logging failed login", e);
        }
    }

    private void clearFailedAttempts(String username) {
        loginAttempts.remove(username);
        lastLoginAttempt.remove(username);
    }

    private void logActivity(User user, String action, String details, boolean successful) {
        try {
            ActivityLog log = new ActivityLog();
            log.setUserId(user.getId());
            log.setUsername(user.getUsername());
            log.setAction(action);
            log.setEntity("USER");
            log.setDetails(details);
            log.setLevel(ActivityLog.LogLevel.INFO);
            log.setSuccessful(successful);

            logActivityToDatabase(log);
        } catch (Exception e) {
            logger.error("Error logging activity", e);
        }
    }

    private void logActivityToDatabase(ActivityLog log) throws SQLException {
        try (Connection conn = databaseConfig.getConnection()) {
            String sql = """
                INSERT INTO activity_logs (user_id, username, action, entity, entity_id, details, 
                ip_address, user_agent, level, timestamp, successful, error_message)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;

            try (PreparedStatement stmt = conn.prepareStatement(sql)) {
                stmt.setObject(1, log.getUserId());
                stmt.setString(2, log.getUsername());
                stmt.setString(3, log.getAction());
                stmt.setString(4, log.getEntity());
                stmt.setString(5, log.getEntityId());
                stmt.setString(6, log.getDetails());
                stmt.setString(7, log.getIpAddress());
                stmt.setString(8, log.getUserAgent());
                stmt.setString(9, log.getLevel().name());
                stmt.setTimestamp(10, Timestamp.valueOf(log.getTimestamp()));
                stmt.setBoolean(11, log.isSuccessful());
                stmt.setString(12, log.getErrorMessage());

                stmt.executeUpdate();
            }
        }
    }

    private void startSessionCleanup() {
        Thread cleanupThread = new Thread(() -> {
            while (true) {
                try {
                    Thread.sleep(300000); // 5 minutes
                    cleanupExpiredSessions();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        });

        cleanupThread.setDaemon(true);
        cleanupThread.setName("SessionCleanup");
        cleanupThread.start();
    }

    private void cleanupExpiredSessions() {
        LocalDateTime now = LocalDateTime.now();
        activeSessions.entrySet().removeIf(entry -> {
            UserSession session = entry.getValue();
            if (session.isExpired()) {
                logger.debug("Removing expired session: {}", entry.getKey());
                return true;
            }
            return false;
        });
    }

    // Inner classes

    public static class UserSession {
        private final String sessionId;
        private final Long userId;
        private final String username;
        private final String accessToken;
        private final String refreshToken;
        private final LocalDateTime createdAt;
        private LocalDateTime expiresAt;

        public UserSession(String sessionId, Long userId, String username,
                           String accessToken, String refreshToken,
                           LocalDateTime createdAt, LocalDateTime expiresAt) {
            this.sessionId = sessionId;
            this.userId = userId;
            this.username = username;
            this.accessToken = accessToken;
            this.refreshToken = refreshToken;
            this.createdAt = createdAt;
            this.expiresAt = expiresAt;
        }

        public boolean isExpired() {
            return LocalDateTime.now().isAfter(expiresAt);
        }

        // Getters and setters
        public String getSessionId() { return sessionId; }
        public Long getUserId() { return userId; }
        public String getUsername() { return username; }
        public String getAccessToken() { return accessToken; }
        public String getRefreshToken() { return refreshToken; }
        public LocalDateTime getCreatedAt() { return createdAt; }
        public LocalDateTime getExpiresAt() { return expiresAt; }
        public void setExpiresAt(LocalDateTime expiresAt) { this.expiresAt = expiresAt; }
    }

    public static class AuthenticationException extends Exception {
        public AuthenticationException(String message) {
            super(message);
        }

        public AuthenticationException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}