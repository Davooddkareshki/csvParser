package org.example.schema;

import java.util.List;
import java.util.stream.Collectors;

public class SchemaDefinition {
    private String tableName;
    private String errorTableName;
    private List<ColumnInfo> columns;

    public SchemaDefinition(String tableName, String errorTableName, List<ColumnInfo> columns) {
        this.tableName = tableName;
        this.errorTableName = errorTableName;
        this.columns = columns;
    }

    // Getters
    public String getTableName() { return tableName; }
    public String getErrorTableName() { return errorTableName; }
    public List<ColumnInfo> getColumns() { return columns; }

    public List<ColumnInfo> getPrimaryKeyColumns() {
        return columns.stream()
                .filter(ColumnInfo::isPrimaryKey)
                .collect(Collectors.toList());
    }

    public List<ColumnInfo> getColumnsToInsert() {
        return columns.stream()
                .filter(ColumnInfo::isInsertToDb)
                .collect(Collectors.toList());
    }
}

