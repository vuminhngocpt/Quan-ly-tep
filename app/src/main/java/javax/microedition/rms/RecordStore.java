package javax.microedition.rms;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class RecordStore {
    private static final ConcurrentHashMap<String, RecordStore> STORES = new ConcurrentHashMap<String, RecordStore>();

    private final String name;
    private final Map<Integer, byte[]> records = new LinkedHashMap<Integer, byte[]>();
    private int nextId = 1;
    private int version = 1;
    private long lastModified = System.currentTimeMillis();

    private RecordStore(String name) {
        this.name = name;
    }

    public static RecordStore openRecordStore(String recordStoreName, boolean createIfNecessary)
            throws RecordStoreException {
        if (recordStoreName == null || recordStoreName.isEmpty()) {
            throw new RecordStoreException("Invalid record store name");
        }
        RecordStore existing = STORES.get(recordStoreName);
        if (existing != null) {
            return existing;
        }
        if (!createIfNecessary) {
            throw new RecordStoreException("RecordStore not found: " + recordStoreName);
        }
        RecordStore created = new RecordStore(recordStoreName);
        RecordStore prev = STORES.putIfAbsent(recordStoreName, created);
        return prev != null ? prev : created;
    }

    public static void deleteRecordStore(String recordStoreName) throws RecordStoreException {
        if (recordStoreName != null) {
            STORES.remove(recordStoreName);
        }
    }

    public static String[] listRecordStores() {
        return STORES.keySet().toArray(new String[0]);
    }

    public void closeRecordStore() throws RecordStoreException {
    }

    public String getName() throws RecordStoreException {
        return name;
    }

    public int getVersion() throws RecordStoreException {
        return version;
    }

    public long getLastModified() throws RecordStoreException {
        return lastModified;
    }

    public int getNumRecords() throws RecordStoreException {
        synchronized (records) {
            return records.size();
        }
    }

    public int getSize() throws RecordStoreException {
        synchronized (records) {
            int total = 0;
            for (byte[] data : records.values()) {
                if (data != null) total += data.length;
            }
            return total;
        }
    }

    public int getSizeAvailable() throws RecordStoreException {
        return 1024 * 1024;
    }

    public int addRecord(byte[] newData, int offset, int numBytes) throws RecordStoreException {
        synchronized (records) {
            byte[] copy = copySlice(newData, offset, numBytes);
            int id = nextId++;
            records.put(id, copy);
            version++;
            lastModified = System.currentTimeMillis();
            return id;
        }
    }

    public void deleteRecord(int recordId) throws RecordStoreException {
        synchronized (records) {
            if (!records.containsKey(recordId)) {
                throw new InvalidRecordIDException("Invalid recordId: " + recordId);
            }
            records.remove(recordId);
            version++;
            lastModified = System.currentTimeMillis();
        }
    }

    public byte[] getRecord(int recordId) throws RecordStoreException {
        synchronized (records) {
            if (!records.containsKey(recordId)) {
                throw new InvalidRecordIDException("Invalid recordId: " + recordId);
            }
            byte[] src = records.get(recordId);
            return src != null ? src.clone() : new byte[0];
        }
    }

    public void setRecord(int recordId, byte[] newData, int offset, int numBytes)
            throws RecordStoreException {
        synchronized (records) {
            if (!records.containsKey(recordId)) {
                throw new InvalidRecordIDException("Invalid recordId: " + recordId);
            }
            records.put(recordId, copySlice(newData, offset, numBytes));
            version++;
            lastModified = System.currentTimeMillis();
        }
    }

    public RecordEnumeration enumerateRecords(
            RecordFilter filter, RecordComparator comparator, boolean keepUpdated) {
        return new RecordEnumeration() {
            private final Integer[] ids;
            private int cursor = 0;

            {
                synchronized (records) {
                    ids = records.keySet().toArray(new Integer[0]);
                }
            }

            @Override
            public int numRecords() {
                return ids.length;
            }

            @Override
            public byte[] nextRecord() throws InvalidRecordIDException, RecordStoreException {
                if (!hasNextElement()) {
                    throw new InvalidRecordIDException("No more records");
                }
                return getRecord(ids[cursor++]);
            }

            @Override
            public int nextRecordId() throws InvalidRecordIDException {
                if (!hasNextElement()) {
                    throw new InvalidRecordIDException("No more records");
                }
                return ids[cursor++];
            }

            @Override
            public byte[] previousRecord() throws InvalidRecordIDException, RecordStoreException {
                if (!hasPreviousElement()) {
                    throw new InvalidRecordIDException("No previous records");
                }
                return getRecord(ids[--cursor]);
            }

            @Override
            public int previousRecordId() throws InvalidRecordIDException {
                if (!hasPreviousElement()) {
                    throw new InvalidRecordIDException("No previous records");
                }
                return ids[--cursor];
            }

            @Override
            public boolean hasNextElement() {
                return cursor < ids.length;
            }

            @Override
            public boolean hasPreviousElement() {
                return cursor > 0;
            }

            @Override
            public void reset() {
                cursor = 0;
            }

            @Override
            public void rebuild() {
                cursor = 0;
            }

            @Override
            public void keepUpdated(boolean keepUpdated) {
            }

            @Override
            public boolean isKeptUpdated() {
                return false;
            }

            @Override
            public void destroy() {
            }
        };
    }

    private static byte[] copySlice(byte[] src, int offset, int numBytes) {
        if (src == null || numBytes <= 0) {
            return new byte[0];
        }
        int safeOffset = Math.max(0, Math.min(offset, src.length));
        int safeLen = Math.max(0, Math.min(numBytes, src.length - safeOffset));
        byte[] out = new byte[safeLen];
        if (safeLen > 0) {
            System.arraycopy(src, safeOffset, out, 0, safeLen);
        }
        return out;
    }
}
