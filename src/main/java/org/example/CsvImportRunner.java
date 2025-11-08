package org.example;

import org.example.schema.ColumnInfo;
import org.example.schema.SchemaDefinition;
import org.example.service.CsvProcessingService;
import org.example.service.DatabaseService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Scanner;

@Component
public class CsvImportRunner implements CommandLineRunner {

    @Autowired
    private DatabaseService databaseService;

    @Autowired
    private CsvProcessingService csvProcessingService;

    @Autowired
    private ConfigurableApplicationContext context;

    @Override
    public void run(String... args) throws Exception {

        try (Scanner scanner = new Scanner(System.in)) {
            System.out.println("--- Welcome to the CSV Importer ---");

            // Get Schema Information (Interactive)
            System.out.println("--- Section 1: Define Schema ---");
            System.out.print("Main data table name: ");
            String dataTableName = scanner.nextLine();

            System.out.print("Error table name: ");
            String errorTableName = scanner.nextLine();

            System.out.println("\n--- Define Columns ---");
            System.out.println("Please enter all column names, separated by a comma (,):");
            System.out.print("Names: ");
            String[] names = scanner.nextLine().split(",");

            System.out.println("\nPlease enter the data type for each column, in the same order (e.g., Integer, varchar(100), decimal(10,2)...):");
            System.out.print("Types: ");
            String[] types = scanner.nextLine().split(",");

            System.out.println("\nShould columns be inserted into the database? (y/n) (in the same order):");
            System.out.print("Insert status (y/n): ");
            String[] inserts = scanner.nextLine().split(",");

            // Primary Key Logic
            System.out.println("\nDo you want to use one or more of these columns as a Primary Key? (y/n):");
            List<String> pkNames = new ArrayList<>();
            if (scanner.nextLine().trim().equalsIgnoreCase("y")) {
                System.out.println("Please enter the primary key column names, separated by a comma (,):");
                System.out.print("PK Names: ");
                pkNames = Arrays.asList(scanner.nextLine().split(","));
            } else {
                System.out.println("OK. An 'id INT AUTO_INCREMENT' column will be added as the primary key.");
            }
            // End Primary Key Logic

            // Validate User Input
            if (names.length != types.length || names.length != inserts.length) {
                System.err.println("Error: The count of names (" + names.length +
                        "), types (" + types.length +
                        "), and insert statuses (" + inserts.length + ") do not match.");
                System.err.println("Please run the program again.");
                return;
            }

            // Build Column List
            List<ColumnInfo> columns = new ArrayList<>();
            for (int i = 0; i < names.length; i++) {
                String name = names[i].trim();
                String type = types[i].trim();
                boolean insertToDb = inserts[i].trim().equalsIgnoreCase("y");
                boolean isPk = pkNames.stream().anyMatch(pkName -> pkName.trim().equalsIgnoreCase(name));

                columns.add(new ColumnInfo(name, type, isPk, insertToDb));
            }

            System.out.println("Schema successfully defined with " + columns.size() + " columns.");
            SchemaDefinition schema = new SchemaDefinition(dataTableName, errorTableName, columns);

            // Get File Paths
            System.out.println("\n--- Section 2: Input Files ---");
            System.out.println("Please enter the full path for each CSV file, one by one.");
            System.out.println("(Press Enter on an empty line to finish)");

            List<String> filePaths = new ArrayList<>();
            while (true) {
                System.out.print("File path: ");
                String path = scanner.nextLine();
                if (path == null || path.trim().isEmpty()) {
                    break;
                }
                if (path.startsWith("\"") && path.endsWith("\"")) {
                    path = path.substring(1, path.length() - 1);
                }
                filePaths.add(path);
            }

            // Start Processing
            System.out.println("\n--- Start Processing ---");

            // Prepare database tables
            databaseService.createTables(schema);

            // Process each file
            for (String path : filePaths) {
                System.out.println("--- Processing file: " + path + " ---");
                try {
                    csvProcessingService.processFile(path, schema);
                    System.out.println("--- Successfully finished file: " + path + " ---");
                } catch (Exception e) {
                    System.err.println("!!! FAILED to process file: " + path + ". Transaction rolled back. Check error table for details. !!!");
                    System.err.println("Error details: " + e.getMessage());
                }
            }
            System.out.println("All files processed.");

        }

        // shut down the Spring application
        SpringApplication.exit(context, () -> 0);
    }
}

