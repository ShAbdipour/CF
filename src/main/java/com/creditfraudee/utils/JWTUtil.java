package com.creditfraudee.utils;

import com.creditfraudee.config.AppConfig;
import com.creditfraudee.models.User;
import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.crypto.SecretKey;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

public class JWTUtil {
    private static final Logger logger = LoggerFactory.getLogger(JWTUtil.class);
    private static JWTUtil instance;
    private final SecretKey secretKey;
    private final AppConfig appConfig;

    private JWTUtil() {
        appConfig = AppConfig.getInstance();
        String secret = appConfig.getJwtSecret();

        // Ensure the key is long enough for HS256
        if (secret.length() < 32) {
            secret = secret + "0".repeat(32 - secret.length());
        }

        this.secretKey = Keys.hmacShaKeyFor(secret.getBytes());
    }

    public static synchronized JWTUtil getInstance() {
        if (instance == null) {
            instance = new JWTUtil();
        }
        return instance;
    }

    /**
     * Generate JWT token for user authentication
     */
    public String generateToken(User user) {
        try {
            Map<String, Object> claims = new HashMap<>();
            claims.put("userId", user.getId());
            claims.put("username", user.getUsername());
            claims.put("email", user.getEmail());
            claims.put("role", user.getRole().name());
            claims.put("fullName", user.getFullName());
            claims.put("active", user.isActive());

            Date now = new Date();
            Date expiration = Date.from(
                    LocalDateTime.now()
                            .plusHours(appConfig.getJwtExpirationHours())
                            .atZone(ZoneId.systemDefault())
                            .toInstant()
            );

            String token = Jwts.builder()
                    .setClaims(claims)
                    .setSubject(user.getUsername())
                    .setIssuedAt(now)
                    .setExpiration(expiration)
                    .setIssuer("FraudDetectionApp")
                    .signWith(secretKey, SignatureAlgorithm.HS256)
                    .compact();

            logger.debug("JWT token generated for user: {}", user.getUsername());
            return token;

        } catch (Exception e) {
            logger.error("Error generating JWT token for user: {}", user.getUsername(), e);
            throw new RuntimeException("Token generation failed", e);
        }
    }

    /**
     * Generate refresh token with longer expiration
     */
    public String generateRefreshToken(User user) {
        try {
            Map<String, Object> claims = new HashMap<>();
            claims.put("userId", user.getId());
            claims.put("username", user.getUsername());
            claims.put("tokenType", "REFRESH");

            Date now = new Date();
            Date expiration = Date.from(
                    LocalDateTime.now()
                            .plusDays(30) // Refresh token expires in 30 days
                            .atZone(ZoneId.systemDefault())
                            .toInstant()
            );

            return Jwts.builder()
                    .setClaims(claims)
                    .setSubject(user.getUsername())
                    .setIssuedAt(now)
                    .setExpiration(expiration)
                    .setIssuer("FraudDetectionApp")
                    .signWith(secretKey, SignatureAlgorithm.HS256)
                    .compact();

        } catch (Exception e) {
            logger.error("Error generating refresh token for user: {}", user.getUsername(), e);
            throw new RuntimeException("Refresh token generation failed", e);
        }
    }

    /**
     * Validate and parse JWT token
     */
    public Claims validateToken(String token) {
        try {
            return Jwts.parserBuilder()
                    .setSigningKey(secretKey)
                    .build()
                    .parseClaimsJws(token)
                    .getBody();
        } catch (ExpiredJwtException e) {
            logger.warn("JWT token expired: {}", e.getMessage());
            throw new RuntimeException("Token expired", e);
        } catch (MalformedJwtException e) {
            logger.warn("Malformed JWT token: {}", e.getMessage());
            throw new RuntimeException("Invalid token format", e);
        } catch (SignatureException e) {
            logger.warn("Invalid JWT signature: {}", e.getMessage());
            throw new RuntimeException("Invalid token signature", e);
        } catch (Exception e) {
            logger.error("Error validating JWT token", e);
            throw new RuntimeException("Token validation failed", e);
        }
    }

    /**
     * Extract username from token
     */
    public String extractUsername(String token) {
        Claims claims = validateToken(token);
        return claims.getSubject();
    }

    /**
     * Extract user ID from token
     */
    public Long extractUserId(String token) {
        Claims claims = validateToken(token);
        return claims.get("userId", Long.class);
    }

    /**
     * Extract user role from token
     */
    public String extractUserRole(String token) {
        Claims claims = validateToken(token);
        return claims.get("role", String.class);
    }

    /**
     * Check if token is expired
     */
    public boolean isTokenExpired(String token) {
        try {
            Claims claims = validateToken(token);
            return claims.getExpiration().before(new Date());
        } catch (Exception e) {
            return true; // Consider invalid tokens as expired
        }
    }

    /**
     * Get token expiration date
     */
    public Date getExpirationDate(String token) {
        Claims claims = validateToken(token);
        return claims.getExpiration();
    }

    /**
     * Check if user has required role
     */
    public boolean hasRole(String token, User.UserRole requiredRole) {
        try {
            String userRole = extractUserRole(token);
            User.UserRole role = User.UserRole.valueOf(userRole);

            // Admin has access to everything
            if (role == User.UserRole.ADMIN) {
                return true;
            }

            return role == requiredRole;
        } catch (Exception e) {
            logger.warn("Error checking user role from token", e);
            return false;
        }
    }

    /**
     * Check if user has any of the required roles
     */
    public boolean hasAnyRole(String token, User.UserRole... requiredRoles) {
        try {
            String userRole = extractUserRole(token);
            User.UserRole role = User.UserRole.valueOf(userRole);

            // Admin has access to everything
            if (role == User.UserRole.ADMIN) {
                return true;
            }

            for (User.UserRole requiredRole : requiredRoles) {
                if (role == requiredRole) {
                    return true;
                }
            }
            return false;
        } catch (Exception e) {
            logger.warn("Error checking user roles from token", e);
            return false;
        }
    }

    /**
     * Extract all claims from token
     */
    public Map<String, Object> extractAllClaims(String token) {
        Claims claims = validateToken(token);
        return new HashMap<>(claims);
    }

    /**
     * Generate session token for temporary access
     */
    public String generateSessionToken(String username, String sessionId) {
        try {
            Map<String, Object> claims = new HashMap<>();
            claims.put("username", username);
            claims.put("sessionId", sessionId);
            claims.put("tokenType", "SESSION");

            Date now = new Date();
            Date expiration = Date.from(
                    LocalDateTime.now()
                            .plusMinutes(appConfig.getSessionTimeoutMinutes())
                            .atZone(ZoneId.systemDefault())
                            .toInstant()
            );

            return Jwts.builder()
                    .setClaims(claims)
                    .setSubject(username)
                    .setIssuedAt(now)
                    .setExpiration(expiration)
                    .setIssuer("FraudDetectionApp")
                    .signWith(secretKey, SignatureAlgorithm.HS256)
                    .compact();

        } catch (Exception e) {
            logger.error("Error generating session token", e);
            throw new RuntimeException("Session token generation failed", e);
        }
    }

    /**
     * Validate session token
     */
    public boolean validateSessionToken(String token, String expectedSessionId) {
        try {
            Claims claims = validateToken(token);
            String tokenType = claims.get("tokenType", String.class);
            String sessionId = claims.get("sessionId", String.class);

            return "SESSION".equals(tokenType) && expectedSessionId.equals(sessionId);
        } catch (Exception e) {
            logger.warn("Invalid session token", e);
            return false;
        }
    }
}