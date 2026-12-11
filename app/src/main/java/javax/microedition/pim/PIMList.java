package javax.microedition.pim;

import java.util.Enumeration;

public interface PIMList {
    String getName();

    void close() throws PIMException;

    Enumeration items() throws PIMException;

    Enumeration items(PIMItem matchingItem) throws PIMException;

    Enumeration items(String matchingValue) throws PIMException;

    Enumeration itemsByCategory(String category) throws PIMException;

    String[] getCategories() throws PIMException;

    boolean isCategory(String category) throws PIMException;

    void addCategory(String category) throws PIMException;

    void deleteCategory(String category, boolean deleteUnassigned) throws PIMException;

    void renameCategory(String currentCategory, String newCategory) throws PIMException;

    int maxCategories();

    boolean isSupportedField(int field);

    int[] getSupportedFields();

    int getFieldDataType(int field);

    String getFieldLabel(int field);

    boolean isSupportedAttribute(int field, int attribute);

    int[] getSupportedAttributes(int field);

    int maxValues(int field);

    int stringArraySize(int field);
}
