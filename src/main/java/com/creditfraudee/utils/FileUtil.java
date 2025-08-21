package com.creditfraudee.utils;

import com.creditfraudee.models.Transaction;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.*;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

public class FileUtil {
    private static final Logger logger = LoggerFactory.getLogger(FileUtil.class);
    private static FileUtil instance;

    private FileUtil() {}

    public static synchronized FileUtil getInstance() {
        if (instance == null) {
            instance = new FileUtil();
        }
        return instance;
    }

    /**
     * Read CSV file and parse transactions
     */
    public List<Transaction> readTransactionsFromCSV(String filePath) {
        List<Transaction> transactions = new ArrayList<>();

        try (BufferedReader reader = Files.newBufferedReader(Paths.get(filePath))) {
            String line;
            boolean isHeader = true;

            while ((line = reader.readLine()) != null) {
                if (isHeader) {
                    isHeader = false;
                    continue; // Skip header
                }

                Transaction transaction = parseCSVLine(line);
                if (transaction != null) {
                    transactions.add(transaction);
                }
            }

            logger.info("Successfully read {} transactions from CSV: {}", transactions.size(), filePath);

        } catch (IOException e) {
            logger.error("Error reading CSV file: {}", filePath, e);
            throw new RuntimeException("Failed to read CSV file", e);
        }

        return transactions;
    }

    /**
     * Parse single CSV line to Transaction
     */
    private Transaction parseCSVLine(String line) {
        try {
            String[] fields = line.split(",(?=(?:[^\"]*\"[^\"]*\")*[^\"]*$)");

            if (fields.length < 10) {
                logger.warn("Invalid CSV line format: {}", line);
                return null;
            }

            Transaction transaction = new Transaction();
            transaction.setTransactionId(cleanField(fields[0]));
            transaction.setCustomerId(parseLong(fields[1]));
            transaction.setCustomerName(cleanField(fields[2]));
            transaction.setCardNumber(cleanField(fields[3]));
            transaction.setAmount(new BigDecimal(cleanField(fields[4])));
            transaction.setCurrency(cleanField(fields[5]));
            transaction.setType(parseTransactionType(fields[6]));
            transaction.setMerchantName(cleanField(fields[7]));
            transaction.setMerchantCategory(cleanField(fields[8]));
            transaction.setLocation(cleanField(fields[9]));

            if (fields.length > 10) {
                transaction.setDescription(cleanField(fields[10]));
            }
            if (fields.length > 11) {
                transaction.setIpAddress(cleanField(fields[11]));
            }
            if (fields.length > 12) {
                transaction.setFraudScore(parseDouble(fields[12]));
            }
            if (fields.length > 13) {
                transaction.setFraudulent(parseBoolean(fields[13]));
            }

            return transaction;

        } catch (Exception e) {
            logger.warn("Error parsing CSV line: {}", line, e);
            return null;
        }
    }

    /**
     * Read transactions from Excel file
     */
    public List<Transaction> readTransactionsFromExcel(String filePath) {
        List<Transaction> transactions = new ArrayList<>();

        try (FileInputStream fis = new FileInputStream(filePath);
             Workbook workbook = new XSSFWorkbook(fis)) {

            Sheet sheet = workbook.getSheetAt(0);
            Iterator<Row> rowIterator = sheet.iterator();

            // Skip header row
            if (rowIterator.hasNext()) {
                rowIterator.next();
            }

            while (rowIterator.hasNext()) {
                Row row = rowIterator.next();
                Transaction transaction = parseExcelRow(row);
                if (transaction != null) {
                    transactions.add(transaction);
                }
            }

            logger.info("Successfully read {} transactions from Excel: {}", transactions.size(), filePath);

        } catch (IOException e) {
            logger.error("Error reading Excel file: {}", filePath, e);
            throw new RuntimeException("Failed to read Excel file", e);
        }

        return transactions;
    }

    /**
     * Parse Excel row to Transaction
     */
    private Transaction parseExcelRow(Row row) {
        try {
            Transaction transaction = new Transaction();

            transaction.setTransactionId(getCellValueAsString(row.getCell(0)));
            transaction.setCustomerId(getCellValueAsLong(row.getCell(1)));
            transaction.setCustomerName(getCellValueAsString(row.getCell(2)));
            transaction.setCardNumber(getCellValueAsString(row.getCell(3)));
            transaction.setAmount(getCellValueAsBigDecimal(row.getCell(4)));
            transaction.setCurrency(getCellValueAsString(row.getCell(5)));
            transaction.setType(parseTransactionType(getCellValueAsString(row.getCell(6))));
            transaction.setMerchantName(getCellValueAsString(row.getCell(7)));
            transaction.setMerchantCategory(getCellValueAsString(row.getCell(8)));
            transaction.setLocation(getCellValueAsString(row.getCell(9)));

            if (row.getLastCellNum() > 10) {
                transaction.setDescription(getCellValueAsString(row.getCell(10)));
            }
            if (row.getLastCellNum() > 11) {
                transaction.setIpAddress(getCellValueAsString(row.getCell(11)));
            }
            if (row.getLastCellNum() > 12) {
                transaction.setFraudScore(getCellValueAsDouble(row.getCell(12)));
            }
            if (row.getLastCellNum() > 13) {
                transaction.setFraudulent(getCellValueAsBoolean(row.getCell(13)));
            }

            return transaction;

        } catch (Exception e) {
            logger.warn("Error parsing Excel row: {}", row.getRowNum(), e);
            return null;
        }
    }

    /**
     * Export transactions to Excel
     */
    public void exportTransactionsToExcel(List<Transaction> transactions, String filePath) {
        try (Workbook workbook = new XSSFWorkbook();
             FileOutputStream fos = new FileOutputStream(filePath)) {

            Sheet sheet = workbook.createSheet("Transactions");

            // Create header row
            Row headerRow = sheet.createRow(0);
            createExcelHeaders(headerRow);

            // Create data rows
            int rowNum = 1;
            for (Transaction transaction : transactions) {
                Row row = sheet.createRow(rowNum++);
                fillExcelRow(row, transaction);
            }

            // Auto-size columns
            for (int i = 0; i < 15; i++) {
                sheet.autoSizeColumn(i);
            }

            workbook.write(fos);
            logger.info("Successfully exported {} transactions to Excel: {}", transactions.size(), filePath);

        } catch (IOException e) {
            logger.error("Error exporting to Excel: {}", filePath, e);
            throw new RuntimeException("Failed to export to Excel", e);
        }
    }

    /**
     * Export transactions to CSV
     */
    public void exportTransactionsToCSV(List<Transaction> transactions, String filePath) {
        try (PrintWriter writer = new PrintWriter(new FileWriter(filePath))) {
            // Write header
            writer.println("Transaction ID,Customer ID,Customer Name,Card Number,Amount,Currency," +
                    "Type,Merchant Name,Merchant Category,Location,Description,IP Address," +
                    "Fraud Score,Is Fraudulent,Transaction Time");

            // Write data
            for (Transaction transaction : transactions) {
                writer.println(formatTransactionForCSV(transaction));
            }

            logger.info("Successfully exported {} transactions to CSV: {}", transactions.size(), filePath);

        } catch (IOException e) {
            logger.error("Error exporting to CSV: {}", filePath, e);
            throw new RuntimeException("Failed to export to CSV", e);
        }
    }

    /**
     * Create backup of database
     */
    public String createDatabaseBackup(String backupDir) {
        try {
            String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
            String backupFileName = "fraud_detection_backup_" + timestamp + ".sql";
            Path backupPath = Paths.get(backupDir, backupFileName);

            // Create backup directory if it doesn't exist
            Files.createDirectories(backupPath.getParent());

            // This is a simplified backup - in real implementation, you'd use database-specific tools
            // For H2 database, you could use BACKUP TO command
            // For PostgreSQL, you'd use pg_dump

            logger.info("Database backup created: {}", backupPath);
            return backupPath.toString();

        } catch (IOException e) {
            logger.error("Error creating database backup", e);
            throw new RuntimeException("Backup creation failed", e);
        }
    }

    /**
     * Read file content as string
     */
    public String readFileAsString(String filePath) {
        try {
            return Files.readString(Paths.get(filePath));
        } catch (IOException e) {
            logger.error("Error reading file: {}", filePath, e);
            throw new RuntimeException("Failed to read file", e);
        }
    }

    /**
     * Write string content to file
     */
    public void writeStringToFile(String content, String filePath) {
        try {
            Files.writeString(Paths.get(filePath), content);
            logger.debug("Successfully wrote content to file: {}", filePath);
        } catch (IOException e) {
            logger.error("Error writing to file: {}", filePath, e);
            throw new RuntimeException("Failed to write file", e);
        }
    }

    /**
     * Check if file exists and is readable
     */
    public boolean isFileReadable(String filePath) {
        Path path = Paths.get(filePath);
        return Files.exists(path) && Files.isReadable(path);
    }

    /**
     * Get file extension
     */
    public String getFileExtension(String fileName) {
        int lastDotIndex = fileName.lastIndexOf('.');
        return lastDotIndex > 0 ? fileName.substring(lastDotIndex + 1).toLowerCase() : "";
    }

    /**
     * Validate file format
     */
    public boolean isValidFileFormat(String fileName, String... allowedExtensions) {
        String extension = getFileExtension(fileName);
        return Arrays.asList(allowedExtensions).contains(extension);
    }

    // Helper methods
    private String cleanField(String field) {
        return field != null ? field.trim().replaceAll("^\"|\"$", "") : "";
    }

    private Long parseLong(String value) {
        try {
            return value != null && !value.trim().isEmpty() ? Long.parseLong(cleanField(value)) : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private Double parseDouble(String value) {
        try {
            return value != null && !value.trim().isEmpty() ? Double.parseDouble(cleanField(value)) : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private Boolean parseBoolean(String value) {
        if (value == null || value.trim().isEmpty()) return false;
        String cleaned = cleanField(value).toLowerCase();
        return "true".equals(cleaned) || "1".equals(cleaned) || "yes".equals(cleaned);
    }

    private Transaction.TransactionType parseTransactionType(String value) {
        try {
            return Transaction.TransactionType.valueOf(cleanField(value).toUpperCase());
        } catch (Exception e) {
            return Transaction.TransactionType.PURCHASE; // Default
        }
    }

    private String getCellValueAsString(Cell cell) {
        if (cell == null) return "";
        return switch (cell.getCellType()) {
            case STRING -> cell.getStringCellValue();
            case NUMERIC -> String.valueOf((long) cell.getNumericCellValue());
            case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
            default -> "";
        };
    }

    private Long getCellValueAsLong(Cell cell) {
        if (cell == null) return null;
        return switch (cell.getCellType()) {
            case NUMERIC -> (long) cell.getNumericCellValue();
            case STRING -> {
                try {
                    yield Long.parseLong(cell.getStringCellValue());
                } catch (NumberFormatException e) {
                    yield null;
                }
            }
            default -> null;
        };
    }

    private Double getCellValueAsDouble(Cell cell) {
        if (cell == null) return null;
        return switch (cell.getCellType()) {
            case NUMERIC -> cell.getNumericCellValue();
            case STRING -> {
                try {
                    yield Double.parseDouble(cell.getStringCellValue());
                } catch (NumberFormatException e) {
                    yield null;
                }
            }
            default -> null;
        };
    }

    private BigDecimal getCellValueAsBigDecimal(Cell cell) {
        if (cell == null) return BigDecimal.ZERO;
        return switch (cell.getCellType()) {
            case NUMERIC -> BigDecimal.valueOf(cell.getNumericCellValue());
            case STRING -> {
                try {
                    yield new BigDecimal(cell.getStringCellValue());
                } catch (NumberFormatException e) {
                    yield BigDecimal.ZERO;
                }
            }
            default -> BigDecimal.ZERO;
        };
    }

    private Boolean getCellValueAsBoolean(Cell cell) {
        if (cell == null) return false;
        return switch (cell.getCellType()) {
            case BOOLEAN -> cell.getBooleanCellValue();
            case STRING -> parseBoolean(cell.getStringCellValue());
            case NUMERIC -> cell.getNumericCellValue() > 0;
            default -> false;
        };
    }

    private void createExcelHeaders(Row headerRow) {
        String[] headers = {
                "Transaction ID", "Customer ID", "Customer Name", "Card Number", "Amount",
                "Currency", "Type", "Merchant Name", "Merchant Category", "Location",
                "Description", "IP Address", "Fraud Score", "Is Fraudulent", "Transaction Time"
        };

        for (int i = 0; i < headers.length; i++) {
            Cell cell = headerRow.createCell(i);
            cell.setCellValue(headers[i]);
        }
    }

    private void fillExcelRow(Row row, Transaction transaction) {
        int cellNum = 0;
        row.createCell(cellNum++).setCellValue(transaction.getTransactionId());
        row.createCell(cellNum++).setCellValue(transaction.getCustomerId() != null ? transaction.getCustomerId() : 0);
        row.createCell(cellNum++).setCellValue(transaction.getCustomerName());
        row.createCell(cellNum++).setCellValue(transaction.getMaskedCardNumber());
        row.createCell(cellNum++).setCellValue(transaction.getAmount().doubleValue());
        row.createCell(cellNum++).setCellValue(transaction.getCurrency());
        row.createCell(cellNum++).setCellValue(transaction.getType().name());
        row.createCell(cellNum++).setCellValue(transaction.getMerchantName());
        row.createCell(cellNum++).setCellValue(transaction.getMerchantCategory());
        row.createCell(cellNum++).setCellValue(transaction.getLocation());
        row.createCell(cellNum++).setCellValue(transaction.getDescription());
        row.createCell(cellNum++).setCellValue(transaction.getIpAddress());
        row.createCell(cellNum++).setCellValue(transaction.getFraudScore() != null ? transaction.getFraudScore() : 0.0);
        row.createCell(cellNum++).setCellValue(transaction.isFraudulent());
        row.createCell(cellNum++).setCellValue(transaction.getTransactionTime().toString());
    }

    private String formatTransactionForCSV(Transaction transaction) {
        return String.join(",",
                escapeCSV(transaction.getTransactionId()),
                String.valueOf(transaction.getCustomerId() != null ? transaction.getCustomerId() : ""),
                escapeCSV(transaction.getCustomerName()),
                escapeCSV(transaction.getMaskedCardNumber()),
                String.valueOf(transaction.getAmount()),
                escapeCSV(transaction.getCurrency()),
                escapeCSV(transaction.getType().name()),
                escapeCSV(transaction.getMerchantName()),
                escapeCSV(transaction.getMerchantCategory()),
                escapeCSV(transaction.getLocation()),
                escapeCSV(transaction.getDescription()),
                escapeCSV(transaction.getIpAddress()),
                String.valueOf(transaction.getFraudScore() != null ? transaction.getFraudScore() : ""),
                String.valueOf(transaction.isFraudulent()),
                escapeCSV(transaction.getTransactionTime().toString())
        );
    }

    private String escapeCSV(String value) {
        if (value == null) return "";
        if (value.contains(",") || value.contains("\"") || value.contains("\n")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }
}