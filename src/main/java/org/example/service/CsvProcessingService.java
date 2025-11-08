package org.example.service;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.example.schema.ColumnInfo;
import org.example.schema.SchemaDefinition;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.BufferedReader;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

@Service
public class CsvProcessingService {

    private final DatabaseService databaseService;

    // batch settings
    private final int BATCH_SIZE = 100000; // max # of rows per batch
    private final long MAX_BATCH_MEMORY = 64 * 1024 * 1024; // memory limit per batch- 256MB

    @Autowired
    public CsvProcessingService(DatabaseService databaseService) {
        this.databaseService = databaseService;
    }

    // processes a single csv file in a transactional manner
    @Transactional
    public void processFile(String filePath, SchemaDefinition schema) {
        String fileName = Paths.get(filePath).getFileName().toString();

        List<CSVRecord> recordBatch = new ArrayList<>(BATCH_SIZE);
        long currentBatchMemory = 0;

        CSVFormat format = CSVFormat.DEFAULT.builder()
                .setHeader() // Assumes first line is header
                .setSkipHeaderRecord(true)
                .build();

        try (BufferedReader reader = Files.newBufferedReader(Paths.get(filePath));
             CSVParser csvParser = new CSVParser(reader, format)) {

            for (CSVRecord record : csvParser) {
                try {
                    // validate the data types
                    validateRecordTypes(record, schema.getColumns());

                    recordBatch.add(record);
                    currentBatchMemory += estimateRecordMemory(record);

                    if (recordBatch.size() >= BATCH_SIZE || currentBatchMemory >= MAX_BATCH_MEMORY) {
                        databaseService.batchInsertData(schema, recordBatch);
                        recordBatch.clear();
                        currentBatchMemory = 0; // Reset counters
                    }

                } catch (Exception e) {
                    // row failure
                    databaseService.insertError(
                            schema.getErrorTableName(),
                            fileName,
                            record.getRecordNumber(),
                            e.getMessage(),
                            String.join(",", record)
                    );
                }
            }

            // final batch executation
            if (!recordBatch.isEmpty()) {
                databaseService.batchInsertData(schema, recordBatch);
            }

        } catch (FileNotFoundException e) {
            System.err.println("Error: File not found " + filePath);
            throw new RuntimeException("File not found: " + filePath, e); // Trigger rollback
        } catch (IOException e) {
            System.err.println("I/O Error reading file " + fileName + ": " + e.getMessage());
            throw new RuntimeException("I/O Error: " + filePath, e); // Trigger rollback
        } catch (Exception e) {
            System.err.println("A critical error occurred while processing " + fileName + ": " + e.getMessage());
            throw new RuntimeException("Failed to process file " + fileName, e); // Trigger rollback
        }
    }

    private long estimateRecordMemory(CSVRecord record) {
        long memory_estimate = 0;
        for (String value : record) {
            if (value != null) {
                memory_estimate += (value.length() * 2) + 16; // 2 bytes per char + 16 bytes overhead
            }
        }
        return memory_estimate;
    }

    private void validateRecordTypes(CSVRecord record, List<ColumnInfo> allColumns) throws Exception {
        if (record.size() != allColumns.size()) {
            throw new Exception("Column count mismatch. Expected " + allColumns.size() +
                    " but file has " + record.size() + ".");
        }

        for (ColumnInfo col : allColumns) {
            if (!record.isMapped(col.getName())) {
                throw new Exception("Missing column in CSV file: '" + col.getName() + "'");
            }

            String data = record.get(col.getName());

            // null/empty value is ok - database service handle it.
            if (data == null || data.trim().isEmpty()) {
                continue;
            }

            // get the base type (like "varchar" from "varchar(100)")
            String baseType = col.getType().toLowerCase().trim().split("\\(")[0];

            try {
                switch (baseType) {
                    case "int":
                    case "integer":
                    case "smallint":
                        Integer.parseInt(data);
                        break;
                    case "long":
                    case "bigint":
                        Long.parseLong(data);
                        break;
                    case "double":
                    case "float":
                    case "numeric":
                        Double.parseDouble(data);
                        break;
                    case "decimal":
                        new java.math.BigDecimal(data);
                        break;
                    case "boolean":
                    case "bit":
                        if (!data.equalsIgnoreCase("true") && !data.equalsIgnoreCase("false") && !data.equals("1") && !data.equals("0")) {
                            throw new NumberFormatException("Not a valid boolean (true/false/1/0)");
                        }
                        break;
                    case "date":
                        java.sql.Date.valueOf(data); // Assumes 'YYYY-MM-DD'
                        break;
                    case "timestamp":
                    case "datetime":
                        java.sql.Timestamp.valueOf(data); // Assumes 'YYYY-MM-DD HH:MM:SS.f...'
                        break;

                    case "string":
                    case "varchar":
                    case "char":
                    case "text":
                    case "enum":
                    case "binary":
                    case "varbinary":
                    case "blob":
                    default:
                        break;
                }
            } catch (Exception e) {
                throw new Exception("Invalid data type for column '" + col.getName() + "'. Expected '" + baseType + "' but got value: '" + data + "'");
            }
        }
    }
}

