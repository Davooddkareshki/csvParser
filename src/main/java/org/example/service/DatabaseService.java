package org.example.service;

import org.example.schema.ColumnInfo;
import org.example.schema.SchemaDefinition;
import org.apache.commons.csv.CSVRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Date;
import java.util.List;
import java.util.stream.Collectors;

@Service
public class DatabaseService {

    private static final Logger log = LoggerFactory.getLogger(DatabaseService.class);

    @Autowired
    private JdbcTemplate jdbcTemplate;

    public void createTables(SchemaDefinition schema) {
        String createDataSql = createTableSql(schema);
        String createErrorSql = createErrorTableSql(schema.getErrorTableName());
        jdbcTemplate.execute(createDataSql);
        jdbcTemplate.execute(createErrorSql);
        log.info("Tables '{}' and '{}' are ready.", schema.getTableName(), schema.getErrorTableName());
    }

    @Transactional
    public void batchInsertData(SchemaDefinition schema, List<CSVRecord> records) {
        String sql = createInsertSql(schema);

        log.info("Committing {} records to the database...", records.size());

        jdbcTemplate.batchUpdate(sql, new BatchPreparedStatementSetter() {
            @Override
            public void setValues(PreparedStatement ps, int i) throws SQLException {
                CSVRecord record = records.get(i);
                List<ColumnInfo> columnsToInsert = schema.getColumnsToInsert();
                int paramIndex = 1;

                for (ColumnInfo col : columnsToInsert) {
                    String data = record.get(col.getName());

                    // Handle null or empty data for non-PK columns
                    if ((data == null || data.isEmpty()) && !col.isPrimaryKey()) {
                        ps.setNull(paramIndex, java.sql.Types.NULL);
                        paramIndex++;
                        continue;
                    }

                    try {
                        // Use the correct setter based on the column type
                        switch (col.getType().toLowerCase().trim().split("\\(")[0]) {
                            case "int":
                            case "integer":
                            case "smallint":
                                ps.setInt(paramIndex, Integer.parseInt(data));
                                break;
                            case "bigint":
                                ps.setLong(paramIndex, Long.parseLong(data));
                                break;
                            case "double":
                            case "float":
                            case "numeric":
                                ps.setDouble(paramIndex, Double.parseDouble(data));
                                break;
                            case "decimal":
                                ps.setBigDecimal(paramIndex, new BigDecimal(data));
                                break;
                            case "boolean":
                            case "bit":
                                ps.setBoolean(paramIndex, Boolean.parseBoolean(data));
                                break;
                            case "date":
                                ps.setDate(paramIndex, Date.valueOf(data)); // Assumes 'YYYY-MM-DD'
                                break;
                            case "timestamp":
                            case "datetime":
                                ps.setTimestamp(paramIndex, Timestamp.valueOf(data)); // Assumes 'YYYY-MM-DD HH:MM:SS'
                                break;
                            case "blob":
                            case "binary":
                            case "varbinary":
                                ps.setBytes(paramIndex, data.getBytes());
                                break;
                            case "char":
                            case "varchar":
                            case "text":
                            case "string":
                            case "enum":   // Treat enum as string
                            default:
                                ps.setString(paramIndex, data);
                                break;
                        }
                    } catch (Exception e) {
                        log.error("Data type conversion error for column '{}' with value '{}'. Setting to NULL.", col.getName(), data, e);
                        ps.setNull(paramIndex, java.sql.Types.NULL);
                    }
                    paramIndex++;
                }
            }

            @Override
            public int getBatchSize() {
                return records.size();
            }
        });
        log.info("Commit complete.");
    }

    @Transactional
    public void insertError(String errorTable, String fileName, long lineNumber, String errorMsg, String rawData) {
        String sql = "INSERT INTO " + errorTable + " (file_name, line_number, error_message, raw_data) VALUES (?, ?, ?, ?)";
        try {
            jdbcTemplate.update(sql, fileName, lineNumber, errorMsg, rawData);
        } catch (Exception e) {
            log.error("CRITICAL: Failed to insert record into error table. Error: {}", e.getMessage());
        }
    }


    // --- Helper Methods ---

    private String createTableSql(SchemaDefinition schema) {
        List<ColumnInfo> columnsToInsert = schema.getColumnsToInsert();
        List<ColumnInfo> primaryKeys = schema.getPrimaryKeyColumns();

        StringBuilder sql = new StringBuilder("CREATE TABLE IF NOT EXISTS " + schema.getTableName() + " (");

        // If no PK is defined by the user, add an auto-incrementing ID
        if (primaryKeys.isEmpty()) {
            sql.append("id INT AUTO_INCREMENT PRIMARY KEY, ");
        }

        // Add all columns
        for (ColumnInfo col : columnsToInsert) {
            sql.append(col.getName())
                    .append(" ")
                    .append(javaTypeToSqlType(col.getType()))
                    .append(", ");
        }

        // If user defined PKs, add them at the end
        if (!primaryKeys.isEmpty()) {
            String pkNames = primaryKeys.stream()
                    .map(ColumnInfo::getName)
                    .collect(Collectors.joining(", "));
            sql.append("PRIMARY KEY (").append(pkNames).append(")");
        } else {
            // Remove the last ", "
            sql.setLength(sql.length() - 2);
        }

        sql.append(");");
        return sql.toString();
    }

    private String createErrorTableSql(String errorTableName) {
        return "CREATE TABLE IF NOT EXISTS " + errorTableName + " ("
                + "id INT AUTO_INCREMENT PRIMARY KEY, "
                + "file_name VARCHAR(255), "
                + "line_number BIGINT, "
                + "error_message VARCHAR(1000), "
                + "raw_data TEXT"
                + ");";
    }

    // batch insertion
    private String createInsertSql(SchemaDefinition schema) {
        List<ColumnInfo> columnsToInsert = schema.getColumnsToInsert();

        String columns = columnsToInsert.stream()
                .map(ColumnInfo::getName)
                .collect(Collectors.joining(", "));

        String placeholders = columnsToInsert.stream()
                .map(c -> "?")
                .collect(Collectors.joining(", "));

        return "INSERT INTO " + schema.getTableName() +
                " (" + columns + ") VALUES (" + placeholders + ")";
    }

    private String javaTypeToSqlType(String javaType) {
        String type = javaType.toLowerCase().trim();

        // handle a type with specified length like ---varchar(100)---
        if (type.contains("(")) {
            return type;
        }

        // Handle other types
        switch (type) {
            case "string":
                return "VARCHAR(255)";
            case "text":
            case "blob":
                return "TEXT"; // or we can use BLOB, but TEXT is a way more useful
            case "int":
            case "integer":
                return "INT";
            case "long":
            case "bigint":
                return "BIGINT";
            case "float":
                return "FLOAT";
            case "double":
                return "DOUBLE";
            case "decimal":
                return "DECIMAL(18, 2)"; // default precision
            case "boolean":
            case "bit":
                return "BOOLEAN";
            case "date":
                return "DATE";
            case "timestamp":
            case "datetime":
                return "TIMESTAMP";
            case "binary":
                return "BINARY";
            case "varbinary":
                return "VARBINARY(255)";
            case "enum":
                return "VARCHAR(255)"; // safe way to handle enum
            case "char":
                return "CHAR(255)";
            default:
                return "VARCHAR(255)"; // default case
        }
    }
}

