package javax.microedition.rms;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.microedition.io.Connector;

public class RecordStore {
    public static final int AUTHMODE_PRIVATE = 0;
    public static final int AUTHMODE_ANY = 1;

    private static final int MAGIC = 0x4A32524D; // "J2RM"
    private static final int VERSION = 1;
    private static final ConcurrentHashMap<String, RecordStore> STORES = new ConcurrentHashMap<String, RecordStore>();

    private final String name;
    private final File storeFile;
    private final Map<Integer, byte[]> records = new LinkedHashMap<Integer, byte[]>();
    private int nextId = 1;
    private int version = 1;
    private long lastModified = System.currentTimeMillis();

    private RecordStore(String name, File storeFile) throws RecordStoreException {
        this.name = name;
        this.storeFile = storeFile;
        if (storeFile != null && storeFile.exists() && storeFile.length() > 0L) {
            loadFromDisk();
        } else {
            saveToDiskQuietly();
        }
    }

    private static File getRmsBaseDir() {
        String prop = System.getProperty("j2me.rms.dir");
        File dir = (prop != null && !prop.trim().isEmpty())
                ? new File(prop.trim())
                : new File(Connector.getRootStorageDir(), "rms");
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        return dir;
    }

    private static File fileForName(String recordStoreName) {
        String safe = recordStoreName.replaceAll("[^a-zA-Z0-9._-]", "_");
        return new File(getRmsBaseDir(), safe + ".rms");
    }

    public static RecordStore openRecordStore(String recordStoreName, boolean createIfNecessary)
            throws RecordStoreException {
        if (recordStoreName == null || recordStoreName.isEmpty() || recordStoreName.length() > 32) {
            throw new IllegalArgumentException("Invalid record store name");
        }
        RecordStore existing = STORES.get(recordStoreName);
        if (existing != null) {
            return existing;
        }
        File file = fileForName(recordStoreName);
        if (!file.exists() && !createIfNecessary) {
            throw new RecordStoreNotFoundException("RecordStore not found: " + recordStoreName);
        }
        RecordStore created = new RecordStore(recordStoreName, file);
        RecordStore prev = STORES.putIfAbsent(recordStoreName, created);
        return prev != null ? prev : created;
    }

    public static RecordStore openRecordStore(
            String recordStoreName,
            boolean createIfNecessary,
            int authmode,
            boolean writable
    ) throws RecordStoreException {
        return openRecordStore(recordStoreName, createIfNecessary);
    }

    public static void deleteRecordStore(String recordStoreName) throws RecordStoreException {
        if (recordStoreName == null || recordStoreName.isEmpty()) {
            throw new IllegalArgumentException("Invalid record store name");
        }
        RecordStore removed = STORES.remove(recordStoreName);
        File file = (removed != null && removed.storeFile != null)
                ? removed.storeFile
                : fileForName(recordStoreName);
        if (file.exists() && !file.delete()) {
            throw new RecordStoreException("Cannot delete RecordStore: " + recordStoreName);
        }
        if (removed == null && !file.exists()) {
            throw new RecordStoreNotFoundException("RecordStore not found: " + recordStoreName);
        }
    }

    public static String[] listRecordStores() {
        List<String> names = new ArrayList<String>(STORES.keySet());
        File dir = getRmsBaseDir();
        File[] files = dir.listFiles();
        if (files != null) {
            for (File f : files) {
                if (f.isFile() && f.getName().endsWith(".rms")) {
                    String baseName = f.getName().substring(0, f.getName().length() - 4);
                    if (!names.contains(baseName)) {
                        names.add(baseName);
                    }
                }
            }
        }
        return names.isEmpty() ? null : names.toArray(new String[0]);
    }

    public void closeRecordStore() throws RecordStoreException {
        synchronized (records) {
            saveToDisk();
        }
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
        File parent = storeFile != null ? storeFile.getParentFile() : null;
        if (parent != null && parent.exists()) {
            long usable = parent.getUsableSpace();
            if (usable > 0L) {
                return usable > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) usable;
            }
        }
        return 1024 * 1024;
    }

    public int getNextRecordID() throws RecordStoreException {
        synchronized (records) {
            return nextId;
        }
    }

    public int addRecord(byte[] newData, int offset, int numBytes) throws RecordStoreException {
        synchronized (records) {
            byte[] copy = copySlice(newData, offset, numBytes);
            int id = nextId++;
            records.put(id, copy);
            version++;
            lastModified = System.currentTimeMillis();
            saveToDiskQuietly();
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
            saveToDiskQuietly();
        }
    }

    public int getRecordSize(int recordId) throws RecordStoreException {
        synchronized (records) {
            if (!records.containsKey(recordId)) {
                throw new InvalidRecordIDException("Invalid recordId: " + recordId);
            }
            byte[] src = records.get(recordId);
            return src != null ? src.length : 0;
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

    public int getRecord(int recordId, byte[] buffer, int offset) throws RecordStoreException {
        synchronized (records) {
            if (!records.containsKey(recordId)) {
                throw new InvalidRecordIDException("Invalid recordId: " + recordId);
            }
            byte[] src = records.get(recordId);
            byte[] data = src != null ? src : new byte[0];
            if (buffer == null) {
                throw new NullPointerException("buffer is null");
            }
            if (offset < 0 || offset + data.length > buffer.length) {
                throw new ArrayIndexOutOfBoundsException("Buffer too small or invalid offset");
            }
            System.arraycopy(data, 0, buffer, offset, data.length);
            return data.length;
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
            saveToDiskQuietly();
        }
    }

    public void addRecordListener(RecordListener listener) {
    }

    public void removeRecordListener(RecordListener listener) {
    }

    public RecordEnumeration enumerateRecords(
            final RecordFilter filter, final RecordComparator comparator, boolean keepUpdated) {
        final List<Integer> matchedIds = new ArrayList<Integer>();
        synchronized (records) {
            for (Map.Entry<Integer, byte[]> entry : records.entrySet()) {
                byte[] val = entry.getValue() != null ? entry.getValue() : new byte[0];
                boolean matched = true;
                if (filter != null) {
                    try {
                        matched = filter.matches(val);
                    } catch (Throwable ignored) {
                        matched = false;
                    }
                }
                if (matched) {
                    matchedIds.add(entry.getKey());
                }
            }
            if (comparator != null && matchedIds.size() > 1) {
                Collections.sort(matchedIds, new Comparator<Integer>() {
                    @Override
                    public int compare(Integer a, Integer b) {
                        byte[] da = records.get(a);
                        byte[] db = records.get(b);
                        try {
                            int res = comparator.compare(
                                    da != null ? da : new byte[0],
                                    db != null ? db : new byte[0]
                            );
                            if (res == RecordComparator.EQUIVALENT) return 0;
                            return res == RecordComparator.PRECEDES ? -1 : 1;
                        } catch (Throwable ignored) {
                            return Integer.compare(a, b);
                        }
                    }
                });
            }
        }
        final Integer[] ids = matchedIds.toArray(new Integer[0]);

        return new RecordEnumeration() {
            private int cursor = 0;

            @Override
            public int numRecords() {
                return ids.length;
            }

            @Override
            public byte[] nextRecord() throws InvalidRecordIDException, RecordStoreException {
                return getRecord(nextRecordId());
            }

            @Override
            public int nextRecordId() throws InvalidRecordIDException {
                if (!hasNextElement()) {
                    throw new InvalidRecordIDException("No more records");
                }
                Integer id = ids[cursor++];
                if (id == null) {
                    throw new InvalidRecordIDException("Enumeration destroyed");
                }
                return id;
            }

            @Override
            public byte[] previousRecord() throws InvalidRecordIDException, RecordStoreException {
                return getRecord(previousRecordId());
            }

            @Override
            public int previousRecordId() throws InvalidRecordIDException {
                if (!hasPreviousElement()) {
                    throw new InvalidRecordIDException("No previous records");
                }
                Integer id = ids[--cursor];
                if (id == null) {
                    throw new InvalidRecordIDException("Enumeration destroyed");
                }
                return id;
            }

            @Override
            public boolean hasNextElement() {
                return cursor >= 0 && cursor < ids.length && ids[cursor] != null;
            }

            @Override
            public boolean hasPreviousElement() {
                return cursor > 0 && cursor - 1 < ids.length && ids[cursor - 1] != null;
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
            public void keepUpdated(boolean keepUpdatedFlag) {
            }

            @Override
            public boolean isKeptUpdated() {
                return false;
            }

            @Override
            public void destroy() {
                Arrays.fill(ids, null);
                cursor = 0;
            }
        };
    }

    private void loadFromDisk() throws RecordStoreException {
        records.clear();
        DataInputStream in = null;
        try {
            in = new DataInputStream(new FileInputStream(storeFile));
            int magic = in.readInt();
            int ver = in.readInt();
            if (magic != MAGIC || ver != VERSION) {
                throw new IOException("Invalid RMS header");
            }
            this.nextId = Math.max(1, in.readInt());
            this.version = Math.max(1, in.readInt());
            this.lastModified = in.readLong();
            int count = in.readInt();
            for (int i = 0; i < count; i++) {
                int id = in.readInt();
                int len = in.readInt();
                byte[] payload = new byte[Math.max(0, len)];
                if (len > 0) {
                    in.readFully(payload);
                }
                records.put(id, payload);
                if (id >= this.nextId) {
                    this.nextId = id + 1;
                }
            }
        } catch (IOException e) {
            throw new RecordStoreException("Failed to load RecordStore: " + e.getMessage());
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (IOException ignored) {
                }
            }
        }
    }

    private void saveToDisk() throws RecordStoreException {
        if (storeFile == null) return;
        File parent = storeFile.getParentFile();
        if (parent != null && !parent.exists()) {
            //noinspection ResultOfMethodCallIgnored
            parent.mkdirs();
        }
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(baos);
        try {
            out.writeInt(MAGIC);
            out.writeInt(VERSION);
            out.writeInt(nextId);
            out.writeInt(version);
            out.writeLong(lastModified);
            out.writeInt(records.size());
            for (Map.Entry<Integer, byte[]> entry : records.entrySet()) {
                out.writeInt(entry.getKey());
                byte[] val = entry.getValue() != null ? entry.getValue() : new byte[0];
                out.writeInt(val.length);
                out.write(val);
            }
            out.flush();
            FileOutputStream fos = new FileOutputStream(storeFile);
            try {
                fos.write(baos.toByteArray());
                fos.flush();
            } finally {
                fos.close();
            }
        } catch (IOException e) {
            throw new RecordStoreException("Failed to save RecordStore: " + e.getMessage());
        }
    }

    private void saveToDiskQuietly() {
        try {
            saveToDisk();
        } catch (RecordStoreException ignored) {
        }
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
