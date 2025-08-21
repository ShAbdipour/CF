package com.creditfraudee.utils;

import com.creditfraudee.config.AppConfig;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.Security;
import java.util.Base64;

public class EncryptionUtil {
    private static final Logger logger = LoggerFactory.getLogger(EncryptionUtil.class);
    private static EncryptionUtil instance;

    private static final String ALGORITHM = "AES";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final String HASH_ALGORITHM = "SHA-256";
    private static final int GCM_IV_LENGTH = 12;
    private static final int GCM_TAG_LENGTH = 16;

    private final SecretKey secretKey;
    private final SecureRandom secureRandom;

    static {
        // Add BouncyCastle provider
        Security.addProvider(new BouncyCastleProvider());
    }

    private EncryptionUtil() {
        AppConfig config = AppConfig.getInstance();
        String keyString = config.getEncryptionKey();

        // Generate secret key from configuration
        this.secretKey = generateKeyFromPassword(keyString);
        this.secureRandom = new SecureRandom();

        logger.info("Encryption utility initialized");
    }

    public static synchronized EncryptionUtil getInstance() {
        if (instance == null) {
            instance = new EncryptionUtil();
        }
        return instance;
    }

    /**
     * Generate AES key from password/string
     */
    private SecretKey generateKeyFromPassword(String password) {
        try {
            MessageDigest sha = MessageDigest.getInstance(HASH_ALGORITHM);
            byte[] key = sha.digest(password.getBytes(StandardCharsets.UTF_8));
            return new SecretKeySpec(key, ALGORITHM);
        } catch (NoSuchAlgorithmException e) {
            logger.error("Error generating encryption key", e);
            throw new RuntimeException("Key generation failed", e);
        }
    }

    /**
     * Generate new AES key
     */
    public SecretKey generateNewKey() {
        try {
            KeyGenerator keyGenerator = KeyGenerator.getInstance(ALGORITHM);
            keyGenerator.init(256);
            return keyGenerator.generateKey();
        } catch (Exception e) {
            logger.error("Error generating new key", e);
            throw new RuntimeException("Key generation failed", e);
        }
    }

    /**
     * Encrypt plaintext using AES-GCM
     */
    public String encrypt(String plaintext) {
        if (plaintext == null || plaintext.isEmpty()) {
            return plaintext;
        }

        try {
            // Generate random IV
            byte[] iv = new byte[GCM_IV_LENGTH];
            secureRandom.nextBytes(iv);

            // Initialize cipher
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            GCMParameterSpec parameterSpec = new GCMParameterSpec(GCM_TAG_LENGTH * 8, iv);
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, parameterSpec);

            // Encrypt data
            byte[] encryptedData = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));

            // Combine IV and encrypted data
            byte[] encryptedWithIv = new byte[iv.length + encryptedData.length];
            System.arraycopy(iv, 0, encryptedWithIv, 0, iv.length);
            System.arraycopy(encryptedData, 0, encryptedWithIv, iv.length, encryptedData.length);

            // Encode to Base64
            return Base64.getEncoder().encodeToString(encryptedWithIv);

        } catch (Exception e) {
            logger.error("Error encrypting data", e);
            throw new RuntimeException("Encryption failed", e);
        }
    }

    /**
     * Decrypt ciphertext using AES-GCM
     */
    public String decrypt(String ciphertext) {
        if (ciphertext == null || ciphertext.isEmpty()) {
            return ciphertext;
        }

        try {
            // Decode from Base64
            byte[] encryptedWithIv = Base64.getDecoder().decode(ciphertext);

            // Extract IV
            byte[] iv = new byte[GCM_IV_LENGTH];
            System.arraycopy(encryptedWithIv, 0, iv, 0, iv.length);

            // Extract encrypted data
            byte[] encryptedData = new byte[encryptedWithIv.length - GCM_IV_LENGTH];
            System.arraycopy(encryptedWithIv, GCM_IV_LENGTH, encryptedData, 0, encryptedData.length);

            // Initialize cipher
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            GCMParameterSpec parameterSpec = new GCMParameterSpec(GCM_TAG_LENGTH * 8, iv);
            cipher.init(Cipher.DECRYPT_MODE, secretKey, parameterSpec);

            // Decrypt data
            byte[] decryptedData = cipher.doFinal(encryptedData);
            return new String(decryptedData, StandardCharsets.UTF_8);

        } catch (Exception e) {
            logger.error("Error decrypting data", e);
            throw new RuntimeException("Decryption failed", e);
        }
    }

    /**
     * Hash password using SHA-256 with salt
     */
    public String hashPassword(String password) {
        return hashPassword(password, generateSalt());
    }

    /**
     * Hash password with provided salt
     */
    public String hashPassword(String password, String salt) {
        try {
            MessageDigest md = MessageDigest.getInstance(HASH_ALGORITHM);
            md.update(salt.getBytes(StandardCharsets.UTF_8));
            byte[] hashedPassword = md.digest(password.getBytes(StandardCharsets.UTF_8));

            // Combine salt and hash
            String hash = Base64.getEncoder().encodeToString(hashedPassword);
            return salt + ":" + hash;

        } catch (NoSuchAlgorithmException e) {
            logger.error("Error hashing password", e);
            throw new RuntimeException("Password hashing failed", e);
        }
    }

    /**
     * Verify password against hash
     */
    public boolean verifyPassword(String password, String hashedPassword) {
        try {
            String[] parts = hashedPassword.split(":");
            if (parts.length != 2) {
                return false;
            }

            String salt = parts[0];
            String expectedHash = hashPassword(password, salt);

            return expectedHash.equals(hashedPassword);

        } catch (Exception e) {
            logger.error("Error verifying password", e);
            return false;
        }
    }

    /**
     * Generate random salt
     */
    public String generateSalt() {
        byte[] salt = new byte[16];
        secureRandom.nextBytes(salt);
        return Base64.getEncoder().encodeToString(salt);
    }

    /**
     * Encrypt sensitive card number
     */
    public String encryptCardNumber(String cardNumber) {
        if (cardNumber == null || cardNumber.length() < 16) {
            return cardNumber;
        }

        // Keep first 4 and last 4 digits, encrypt middle part
        String firstFour = cardNumber.substring(0, 4);
        String lastFour = cardNumber.substring(cardNumber.length() - 4);
        String middlePart = cardNumber.substring(4, cardNumber.length() - 4);

        String encryptedMiddle = encrypt(middlePart);
        return firstFour + encryptedMiddle + lastFour;
    }

    /**
     * Decrypt sensitive card number
     */
    public String decryptCardNumber(String encryptedCardNumber) {
        if (encryptedCardNumber == null || encryptedCardNumber.length() < 8) {
            return encryptedCardNumber;
        }

        try {
            String firstFour = encryptedCardNumber.substring(0, 4);
            String lastFour = encryptedCardNumber.substring(encryptedCardNumber.length() - 4);
            String encryptedMiddle = encryptedCardNumber.substring(4, encryptedCardNumber.length() - 4);

            String middlePart = decrypt(encryptedMiddle);
            return firstFour + middlePart + lastFour;

        } catch (Exception e) {
            logger.warn("Error decrypting card number", e);
            return encryptedCardNumber; // Return as-is if decryption fails
        }
    }

    /**
     * Generate secure random token
     */
    public String generateSecureToken(int length) {
        byte[] token = new byte[length];
        secureRandom.nextBytes(token);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(token);
    }

    /**
     * Generate OTP (One-Time Password)
     */
    public String generateOTP(int length) {
        StringBuilder otp = new StringBuilder();
        for (int i = 0; i < length; i++) {
            otp.append(secureRandom.nextInt(10));
        }
        return otp.toString();
    }

    /**
     * Hash data using SHA-256
     */
    public String hash(String data) {
        try {
            MessageDigest md = MessageDigest.getInstance(HASH_ALGORITHM);
            byte[] hashedData = md.digest(data.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(hashedData);
        } catch (NoSuchAlgorithmException e) {
            logger.error("Error hashing data", e);
            throw new RuntimeException("Hashing failed", e);
        }
    }

    /**
     * Verify data integrity
     */
    public boolean verifyHash(String data, String expectedHash) {
        try {
            String actualHash = hash(data);
            return actualHash.equals(expectedHash);
        } catch (Exception e) {
            logger.error("Error verifying hash", e);
            return false;
        }
    }

    /**
     * Encrypt sensitive data with additional metadata
     */
    public String encryptWithMetadata(String plaintext, String metadata) {
        String combined = plaintext + "|" + metadata;
        return encrypt(combined);
    }

    /**
     * Decrypt and extract metadata
     */
    public String[] decryptWithMetadata(String ciphertext) {
        String decrypted = decrypt(ciphertext);
        return decrypted.split("\\|", 2);
    }
}
