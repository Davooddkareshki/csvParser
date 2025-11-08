package org.example.schema;

public class ColumnInfo {
    private String name;
    private String type;
    private boolean isPrimaryKey;
    private boolean insertToDb;

    public ColumnInfo(String name, String type, boolean isPrimaryKey, boolean insertToDb) {
        this.name = name;
        this.type = type;
        this.isPrimaryKey = isPrimaryKey;
        this.insertToDb = insertToDb;
    }

    // Getters
    public String getName() { return name; }
    public String getType() { return type; }
    public boolean isPrimaryKey() { return isPrimaryKey; }
    public boolean isInsertToDb() { return insertToDb; }
}

