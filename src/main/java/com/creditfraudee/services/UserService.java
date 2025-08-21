package com.creditfraudee.services;

import com.creditfraudee.models.User;
import com.creditfraudee.models.ActivityLog;
import com.creditfraudee.utils.EncryptionUtil;
import com.creditfraudee.utils.ValidationUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.*;
import java.time.LocalDateTime;
import java.util.*;

public class UserService {
    private static final Logger logger = LoggerFactory.getLogger(UserService.class);
    private static UserService instance;

    private final DatabaseService databaseService;
    private final EncryptionUtil encryptionUtil;
    private final ValidationUtil validationUtil;

    private UserService() {
        this.databaseService = DatabaseService.getInstance();
        this.encryptionUtil = EncryptionUtil.getInstance();
        this.validationUtil = ValidationUtil.getInstance();
    }

    public static synchronized UserService getInstance() {
        if (instance == null) {
            instance = new UserService();
        }
        return instance;
    }

    /**
     * Get users with search criteria
     */
    public List<User> getUsers(SearchCriteria criteria) throws SQLException {
        StringBuilder sql = new StringBuilder("SELECT * FROM users WHERE 1=1");
        List<Object> parameters = new ArrayList<>();

        buildWhereClause(sql, parameters, criteria);
        sql.append(" ORDER BY created_at DESC");

        return databaseService.executeQuery(sql.toString(), rs -> {
            List<User> users = new ArrayList<>();
            while (rs.next()) {
                users.add(mapUserFromResultSet(rs));
            }
            return users;
        }, parameters.toArray());
    }

    /**
     * Get user by ID
     */
    public User getUserById(Long userId) throws SQLException {
        String sql = "SELECT * FROM users WHERE id = ?";

        return databaseService.executeQuery(sql, rs -> {
            if (rs.next()) {
                return mapUserFromResultSet(rs);
            }
            return null;
        }, userId);
    }

    /**
     * Get user by username
     */
    public User getUserByUsername(String username) throws SQLException {
        String sql = "SELECT * FROM users WHERE username = ?";

        return databaseService.executeQuery(sql, rs -> {
            if (rs.next()) {
                return mapUserFromResultSet(rs);
            }
            return null;
        }, username);
    }

    /**
     * Create new user
     */
    public boolean createUser(User user) throws SQLException {
        // Validate user data
        ValidationUtil.ValidationResult validation = validationUtil.validateUser(user);
        if (!validation.isValid()) {
            throw new IllegalArgumentException("Invalid user data: " + validation.getErrorsAsString());
        }

        // Check if username or email already exists
        if (usernameExists(user.getUsername())) {
            throw new IllegalArgumentException("نام کاربری قبلاً استفاده شده است");
        }

        if (emailExists(user.getEmail())) {
            throw new IllegalArgumentException("ایمیل قبلاً استفاده شده است");
        }

        // Hash password if provided
        String hashedPassword = null;
        if (user.getPassword() != null && !user.getPassword().isEmpty()) {
            hashedPassword = encryptionUtil.hashPassword(user.getPassword());
        }

        String sql = """
            INSERT INTO users (username, email, password, first_name, last_name, role, active,
                             phone_number, department, two_factor_enabled, profile_image_path)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;

        int result = databaseService.executeUpdate(sql,
                user.getUsername(),
                user.getEmail(),
                hashedPassword,
                user.getFirstName(),
                user.getLastName(),
                user.getRole().name(),
                user.isActive(),
                user.getPhoneNumber(),
                user.getDepartment(),
                user.isTwoFactorEnabled(),
                user.getProfileImagePath()
        );

        if (result > 0) {
            logger.info("User created successfully: {}", user.getUsername());
            return true;
        }

        return false;
    }

    /**
     * Update user
     */
    public boolean updateUser(User user) throws SQLException {
        // Validate user data
        ValidationUtil.ValidationResult validation = validationUtil.validateUser(user);
        if (!validation.isValid()) {
            throw new IllegalArgumentException("Invalid user data: " + validation.getErrorsAsString());
        }

        // Check if username or email conflicts with other users
        if (usernameExistsForOtherUser(user.getUsername(), user.getId())) {
            throw new IllegalArgumentException("نام کاربری قبلاً توسط کاربر دیگری استفاده شده است");
        }

        if (emailExistsForOtherUser(user.getEmail(), user.getId())) {
            throw new IllegalArgumentException("ایمیل قبلاً توسط کاربر دیگری استفاده شده است");
        }

        String sql = """
            UPDATE users SET
                username = ?, email = ?, first_name = ?, last_name = ?, role = ?, active = ?,
                phone_number = ?, department = ?, two_factor_enabled = ?, profile_image_path = ?
            WHERE id = ?
            """;

        int result = databaseService.executeUpdate(sql,
                user.getUsername(),
                user.getEmail(),
                user.getFirstName(),
                user.getLastName(),
                user.getRole().name(),
                user.isActive(),
                user.getPhoneNumber(),
                user.getDepartment(),
                user.isTwoFactorEnabled(),
                user.getProfileImagePath(),
                user.getId()
        );

        if (result > 0) {
            logger.info("User updated successfully: {}", user.getUsername());
            return true;
        }

        return false;
    }

    /**
     * Delete user
     */
    public boolean deleteUser(Long userId) throws SQLException {
        return databaseService.executeInTransaction(conn -> {
            // First, anonymize user's activity logs instead of deleting them
            String updateLogsSql = "UPDATE activity_logs SET username = 'DELETED_USER' WHERE user_id = ?";
            try (PreparedStatement stmt = conn.prepareStatement(updateLogsSql)) {
                stmt.setLong(1, userId);
                stmt.executeUpdate();
            }

            // Delete the user
            String deleteUserSql = "DELETE FROM users WHERE id = ?";
            try (PreparedStatement stmt = conn.prepareStatement(deleteUserSql)) {
                stmt.setLong(1, userId);
                int result = stmt.executeUpdate();

                if (result > 0) {
                    logger.info("User deleted successfully: {}", userId);
                    return true;
                }
            }

            return false;
        });
    }

    /**
     * Reset user password
     */
    public boolean resetPassword(Long userId, String newPassword) throws SQLException {
        // Validate password strength
        ValidationUtil.PasswordStrength strength = validationUtil.validatePasswordStrength(newPassword);
        if (!strength.isValid()) {
            throw new IllegalArgumentException("رمز عبور معتبر نیست: " + strength.getFeedback());
        }

        // Hash new password
        String hashedPassword = encryptionUtil.hashPassword(newPassword);

        String sql = "UPDATE users SET password = ? WHERE id = ?";
        int result = databaseService.executeUpdate(sql, hashedPassword, userId);

        if (result > 0) {
            logger.info("Password reset for user ID: {}", userId);
            return true;
        }

        return false;
    }

    /**
     * Get active user count
     */
    public long getActiveUserCount() throws SQLException {
        String sql = "SELECT COUNT(*) FROM users WHERE active = true";

        return databaseService.executeQuery(sql, rs -> {
            if (rs.next()) {
                return rs.getLong(1);
            }
            return 0L;
        });
    }

    /**
     * Get user statistics
     */
    public UserStatistics getUserStatistics() throws SQLException {
        String sql = """
            SELECT 
                COUNT(*) as total_users,
                SUM(CASE WHEN active = true THEN 1 ELSE 0 END) as active_users,
                SUM(CASE WHEN role = 'ADMIN' THEN 1 ELSE 0 END) as admin_users,
                SUM(CASE WHEN role = 'ANALYST' THEN 1 ELSE 0 END) as analyst_users,
                SUM(CASE WHEN role = 'USER' THEN 1 ELSE 0 END) as regular_users,
                SUM(CASE WHEN role = 'VIEWER' THEN 1 ELSE 0 END) as viewer_users,
                SUM(CASE WHEN two_factor_enabled = true THEN 1 ELSE 0 END) as two_factor_enabled,
                SUM(CASE WHEN last_login > NOW() - INTERVAL '30 days' THEN 1 ELSE 0 END) as recent_logins
            FROM users
            """;

        return databaseService.executeQuery(sql, rs -> {
            if (rs.next()) {
                UserStatistics stats = new UserStatistics();
                stats.setTotalUsers(rs.getLong("total_users"));
                stats.setActiveUsers(rs.getLong("active_users"));
                stats.setAdminUsers(rs.getLong("admin_users"));
                stats.setAnalystUsers(rs.getLong("analyst_users"));
                stats.setRegularUsers(rs.getLong("regular_users"));
                stats.setViewerUsers(rs.getLong("viewer_users"));
                stats.setTwoFactorEnabled(rs.getLong("two_factor_enabled"));
                stats.setRecentLogins(rs.getLong("recent_logins"));
                return stats;
            }
            return new UserStatistics();
        });
    }

    /**
     * Get user activity logs
     */
    public List<ActivityLog> getUserActivityLogs(Long userId, int limit) throws SQLException {
        String sql = """
            SELECT * FROM activity_logs 
            WHERE user_id = ? 
            ORDER BY timestamp DESC 
            LIMIT ?
            """;

        return databaseService.executeQuery(sql, rs -> {
            List<ActivityLog> logs = new ArrayList<>();
            while (rs.next()) {
                logs.add(mapActivityLogFromResultSet(rs));
            }
            return logs;
        }, userId, limit);
    }

    /**
     * Log user activity
     */
    public void logActivity(ActivityLog activityLog) throws SQLException {
        String sql = """
            INSERT INTO activity_logs (user_id, username, action, entity, entity_id, details,
                                     ip_address, user_agent, level, timestamp, session_id,
                                     successful, error_message, duration)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;

        databaseService.executeUpdate(sql,
                activityLog.getUserId(),
                activityLog.getUsername(),
                activityLog.getAction(),
                activityLog.getEntity(),
                activityLog.getEntityId(),
                activityLog.getDetails(),
                activityLog.getIpAddress(),
                activityLog.getUserAgent(),
                activityLog.getLevel().name(),
                Timestamp.valueOf(activityLog.getTimestamp()),
                activityLog.getSessionId(),
                activityLog.isSuccessful(),
                activityLog.getErrorMessage(),
                activityLog.getDuration()
        );
    }

    /**
     * Export users to Excel
     */
    public void exportUsersToExcel(String filePath) throws SQLException {
        List<User> users = getUsers(new SearchCriteria());
        // Implementation would use Apache POI to create Excel file
        logger.info("Exported {} users to Excel: {}", users.size(), filePath);
    }

    /**
     * Enable/disable user account
     */
    public boolean toggleUserStatus(Long userId, boolean active) throws SQLException {
        String sql = "UPDATE users SET active = ? WHERE id = ?";
        int result = databaseService.executeUpdate(sql, active, userId);

        if (result > 0) {
            logger.info("User {} status changed to: {}", userId, active ? "active" : "inactive");
            return true;
        }

        return false;
    }

    /**
     * Update user last login time
     */
    public void updateLastLogin(Long userId) throws SQLException {
        String sql = "UPDATE users SET last_login = CURRENT_TIMESTAMP WHERE id = ?";
        databaseService.executeUpdate(sql, userId);
    }

    /**
     * Get users by role
     */
    public List<User> getUsersByRole(User.UserRole role) throws SQLException {
        String sql = "SELECT * FROM users WHERE role = ? AND active = true ORDER BY username";

        return databaseService.executeQuery(sql, rs -> {
            List<User> users = new ArrayList<>();
            while (rs.next()) {
                users.add(mapUserFromResultSet(rs));
            }
            return users;
        }, role.name());
    }

    /**
     * Search users by term
     */
    public List<User> searchUsers(String searchTerm) throws SQLException {
        String sql = """
            SELECT * FROM users 
            WHERE (username LIKE ? OR email LIKE ? OR first_name LIKE ? OR last_name LIKE ?)
            AND active = true
            ORDER BY username
            LIMIT 20
            """;

        String pattern = "%" + searchTerm + "%";

        return databaseService.executeQuery(sql, rs -> {
            List<User> users = new ArrayList<>();
            while (rs.next()) {
                users.add(mapUserFromResultSet(rs));
            }
            return users;
        }, pattern, pattern, pattern, pattern);
    }

    // Private helper methods

    private void buildWhereClause(StringBuilder sql, List<Object> parameters, SearchCriteria criteria) {
        if (criteria.getSearchTerm() != null && !criteria.getSearchTerm().isEmpty()) {
            sql.append(" AND (username LIKE ? OR email LIKE ? OR first_name LIKE ? OR last_name LIKE ?)");
            String searchPattern = "%" + criteria.getSearchTerm() + "%";
            parameters.add(searchPattern);
            parameters.add(searchPattern);
            parameters.add(searchPattern);
            parameters.add(searchPattern);
        }

        if (criteria.getRole() != null && !criteria.getRole().isEmpty()) {
            sql.append(" AND role = ?");
            parameters.add(criteria.getRole());
        }

        if (criteria.getActive() != null) {
            sql.append(" AND active = ?");
            parameters.add(criteria.getActive());
        }
    }

    private boolean usernameExists(String username) throws SQLException {
        String sql = "SELECT COUNT(*) FROM users WHERE username = ?";

        return databaseService.executeQuery(sql, rs -> {
            if (rs.next()) {
                return rs.getInt(1) > 0;
            }
            return false;
        }, username);
    }

    private boolean emailExists(String email) throws SQLException {
        String sql = "SELECT COUNT(*) FROM users WHERE email = ?";

        return databaseService.executeQuery(sql, rs -> {
            if (rs.next()) {
                return rs.getInt(1) > 0;
            }
            return false;
        }, email);
    }

    private boolean usernameExistsForOtherUser(String username, Long userId) throws SQLException {
        String sql = "SELECT COUNT(*) FROM users WHERE username = ? AND id != ?";

        return databaseService.executeQuery(sql, rs -> {
            if (rs.next()) {
                return rs.getInt(1) > 0;
            }
            return false;
        }, username, userId);
    }

    private boolean emailExistsForOtherUser(String email, Long userId) throws SQLException {
        String sql = "SELECT COUNT(*) FROM users WHERE email = ? AND id != ?";

        return databaseService.executeQuery(sql, rs -> {
            if (rs.next()) {
                return rs.getInt(1) > 0;
            }
            return false;
        }, email, userId);
    }

    private User mapUserFromResultSet(ResultSet rs) throws SQLException {
        User user = new User();
        user.setId(rs.getLong("id"));
        user.setUsername(rs.getString("username"));
        user.setEmail(rs.getString("email"));
        user.setPassword(rs.getString("password"));
        user.setFirstName(rs.getString("first_name"));
        user.setLastName(rs.getString("last_name"));

        String role = rs.getString("role");
        if (role != null) {
            user.setRole(User.UserRole.valueOf(role));
        }

        user.setActive(rs.getBoolean("active"));

        Timestamp createdAt = rs.getTimestamp("created_at");
        if (createdAt != null) {
            user.setCreatedAt(createdAt.toLocalDateTime());
        }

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

    private ActivityLog mapActivityLogFromResultSet(ResultSet rs) throws SQLException {
        ActivityLog log = new ActivityLog();
        log.setId(rs.getLong("id"));
        log.setUserId(rs.getLong("user_id"));
        log.setUsername(rs.getString("username"));
        log.setAction(rs.getString("action"));
        log.setEntity(rs.getString("entity"));
        log.setEntityId(rs.getString("entity_id"));
        log.setDetails(rs.getString("details"));
        log.setIpAddress(rs.getString("ip_address"));
        log.setUserAgent(rs.getString("user_agent"));

        String level = rs.getString("level");
        if (level != null) {
            log.setLevel(ActivityLog.LogLevel.valueOf(level));
        }

        Timestamp timestamp = rs.getTimestamp("timestamp");
        if (timestamp != null) {
            log.setTimestamp(timestamp.toLocalDateTime());
        }

        log.setSessionId(rs.getString("session_id"));
        log.setSuccessful(rs.getBoolean("successful"));
        log.setErrorMessage(rs.getString("error_message"));

        Long duration = rs.getLong("duration");
        if (!rs.wasNull()) {
            log.setDuration(duration);
        }

        return log;
    }

    // Helper classes

    public static class SearchCriteria {
        private String searchTerm;
        private String role;
        private Boolean active;

        // Getters and setters
        public String getSearchTerm() { return searchTerm; }
        public void setSearchTerm(String searchTerm) { this.searchTerm = searchTerm; }

        public String getRole() { return role; }
        public void setRole(String role) { this.role = role; }

        public Boolean getActive() { return active; }
        public void setActive(Boolean active) { this.active = active; }
    }

    public static class UserStatistics {
        private long totalUsers;
        private long activeUsers;
        private long adminUsers;
        private long analystUsers;
        private long regularUsers;
        private long viewerUsers;
        private long twoFactorEnabled;
        private long recentLogins;

        // Getters and setters
        public long getTotalUsers() { return totalUsers; }
        public void setTotalUsers(long totalUsers) { this.totalUsers = totalUsers; }

        public long getActiveUsers() { return activeUsers; }
        public void setActiveUsers(long activeUsers) { this.activeUsers = activeUsers; }

        public long getAdminUsers() { return adminUsers; }
        public void setAdminUsers(long adminUsers) { this.adminUsers = adminUsers; }

        public long getAnalystUsers() { return analystUsers; }
        public void setAnalystUsers(long analystUsers) { this.analystUsers = analystUsers; }

        public long getRegularUsers() { return regularUsers; }
        public void setRegularUsers(long regularUsers) { this.regularUsers = regularUsers; }

        public long getViewerUsers() { return viewerUsers; }
        public void setViewerUsers(long viewerUsers) { this.viewerUsers = viewerUsers; }

        public long getTwoFactorEnabled() { return twoFactorEnabled; }
        public void setTwoFactorEnabled(long twoFactorEnabled) { this.twoFactorEnabled = twoFactorEnabled; }

        public long getRecentLogins() { return recentLogins; }
        public void setRecentLogins(long recentLogins) { this.recentLogins = recentLogins; }
    }
}