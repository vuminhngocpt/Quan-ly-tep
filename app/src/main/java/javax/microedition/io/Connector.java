package javax.microedition.io;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.util.Enumeration;
import java.util.Vector;
import javax.microedition.io.file.FileConnection;

public class Connector {
    public static final int READ = 1;
    public static final int WRITE = 2;
    public static final int READ_WRITE = 3;

    private static volatile File rootStorageDir;

    private Connector() {
    }

    public static void setRootStorageDir(File dir) {
        if (dir != null) {
            if (!dir.exists()) {
                //noinspection ResultOfMethodCallIgnored
                dir.mkdirs();
            }
            rootStorageDir = dir;
            ensureDefaultRootDirs(dir);
        }
    }

    public static File getRootStorageDir() {
        if (rootStorageDir == null) {
            File fallback = new File(System.getProperty("java.io.tmpdir", "/tmp"), "j2me_storage");
            if (!fallback.exists()) {
                //noinspection ResultOfMethodCallIgnored
                fallback.mkdirs();
            }
            ensureDefaultRootDirs(fallback);
            rootStorageDir = fallback;
        }
        return rootStorageDir;
    }

    private static void ensureDefaultRootDirs(File base) {
        File sdcardDir = new File(base, "sdcard");
        if (!sdcardDir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            sdcardDir.mkdirs();
        }
    }

    public static Connection open(String name) throws IOException {
        return open(name, READ_WRITE, false);
    }

    public static Connection open(String name, int mode) throws IOException {
        return open(name, mode, false);
    }

    public static Connection open(String name, int mode, boolean timeouts) throws IOException {
        if (name == null || name.trim().isEmpty()) {
            throw new IllegalArgumentException("Connection name is null or empty");
        }
        String trimmed = name.trim();
        if (trimmed.startsWith("file://")) {
            File target = resolveFileUri(trimmed);
            if (mode == WRITE || mode == READ_WRITE) {
                if (target.getParentFile() != null && !target.getParentFile().exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    target.getParentFile().mkdirs();
                }
            }
            return new LocalFileConnection(target, trimmed, mode);
        }
        throw new ConnectionNotFoundException("Unsupported connection scheme: " + trimmed);
    }

    private static File resolveFileUri(String uriStr) throws IOException {
        File base = getRootStorageDir();
        try {
            URI uri = URI.create(uriStr);
            String path = uri.getPath();
            if (path == null || path.isEmpty() || "/".equals(path)) {
                return base;
            }
            String relative = path.startsWith("/") ? path.substring(1) : path;
            File resolved = new File(base, relative).getCanonicalFile();
            File canonicalBase = base.getCanonicalFile();
            String basePath = canonicalBase.getPath();
            String prefix = basePath.endsWith(File.separator) ? basePath : basePath + File.separator;
            String resolvedPath = resolved.getPath();
            if (!resolvedPath.equals(basePath) && !resolvedPath.startsWith(prefix)) {
                throw new SecurityException("Path traversal blocked: " + uriStr);
            }
            return resolved;
        } catch (IllegalArgumentException e) {
            throw new IOException("Invalid file URI: " + uriStr, e);
        }
    }

    public static DataInputStream openDataInputStream(String name) throws IOException {
        return new DataInputStream(openInputStream(name));
    }

    public static DataOutputStream openDataOutputStream(String name) throws IOException {
        return new DataOutputStream(openOutputStream(name));
    }

    public static InputStream openInputStream(String name) throws IOException {
        Connection c = open(name, READ, false);
        try {
            if (c instanceof InputConnection) {
                return ((InputConnection) c).openInputStream();
            }
            if (c instanceof ContentConnection) {
                return ((ContentConnection) c).openInputStream();
            }
            throw new IOException("Stream input not supported for: " + name);
        } finally {
            try {
                c.close();
            } catch (IOException ignored) {
            }
        }
    }

    public static OutputStream openOutputStream(String name) throws IOException {
        Connection c = open(name, WRITE, false);
        try {
            if (c instanceof OutputConnection) {
                return ((OutputConnection) c).openOutputStream();
            }
            if (c instanceof ContentConnection) {
                return ((ContentConnection) c).openOutputStream();
            }
            throw new IOException("Stream output not supported for: " + name);
        } finally {
            try {
                c.close();
            } catch (IOException ignored) {
            }
        }
    }

    private static final class LocalFileConnection implements FileConnection {
        private final File file;
        private final String rawUrl;
        private final int mode;
        private volatile boolean closed = false;

        LocalFileConnection(File file, String rawUrl, int mode) {
            this.file = file;
            this.rawUrl = rawUrl;
            this.mode = mode;
        }

        @Override
        public boolean isOpen() {
            return !closed;
        }

        @Override
        public InputStream openInputStream() throws IOException {
            ensureOpen();
            if (mode == WRITE) {
                throw new IOException("Connection opened in WRITE-only mode");
            }
            if (!file.exists()) {
                throw new IOException("File does not exist: " + file.getAbsolutePath());
            }
            return new FileInputStream(file);
        }

        @Override
        public DataInputStream openDataInputStream() throws IOException {
            return new DataInputStream(openInputStream());
        }

        @Override
        public OutputStream openOutputStream() throws IOException {
            ensureOpen();
            if (mode == READ) {
                throw new IOException("Connection opened in READ-only mode");
            }
            if (file.getParentFile() != null && !file.getParentFile().exists()) {
                //noinspection ResultOfMethodCallIgnored
                file.getParentFile().mkdirs();
            }
            return new FileOutputStream(file);
        }

        @Override
        public OutputStream openOutputStream(long byteOffset) throws IOException {
            ensureOpen();
            if (mode == READ) {
                throw new IOException("Connection opened in READ-only mode");
            }
            if (byteOffset == 0L) {
                return openOutputStream();
            }
            throw new IOException("Offset output stream not supported");
        }

        @Override
        public DataOutputStream openDataOutputStream() throws IOException {
            return new DataOutputStream(openOutputStream());
        }

        @Override
        public long totalSize() {
            return file.getTotalSpace();
        }

        @Override
        public long availableSize() {
            return file.getUsableSpace();
        }

        @Override
        public long usedSize() {
            long total = totalSize();
            long avail = availableSize();
            return total > avail ? total - avail : 0L;
        }

        @Override
        public long directorySize(boolean includeSubDirs) throws IOException {
            ensureOpen();
            if (!file.exists() || !file.isDirectory()) {
                return 0L;
            }
            long total = 0L;
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    if (child.isDirectory()) {
                        if (includeSubDirs) {
                            total += sumDirSize(child);
                        }
                    } else {
                        total += child.length();
                    }
                }
            }
            return total;
        }

        private long sumDirSize(File dir) {
            long sum = 0L;
            File[] children = dir.listFiles();
            if (children != null) {
                for (File child : children) {
                    if (child.isDirectory()) {
                        sum += sumDirSize(child);
                    } else {
                        sum += child.length();
                    }
                }
            }
            return sum;
        }

        @Override
        public long fileSize() throws IOException {
            ensureOpen();
            if (!file.exists() || file.isDirectory()) {
                return -1L;
            }
            return file.length();
        }

        @Override
        public boolean canRead() {
            return file.canRead();
        }

        @Override
        public boolean canWrite() {
            return file.canWrite();
        }

        @Override
        public boolean isHidden() {
            return file.isHidden();
        }

        @Override
        public void setReadable(boolean readable) throws IOException {
            ensureOpen();
            //noinspection ResultOfMethodCallIgnored
            file.setReadable(readable);
        }

        @Override
        public void setWritable(boolean writable) throws IOException {
            ensureOpen();
            //noinspection ResultOfMethodCallIgnored
            file.setWritable(writable);
        }

        @Override
        public void setHidden(boolean hidden) throws IOException {
            ensureOpen();
        }

        @Override
        public void create() throws IOException {
            ensureOpen();
            if (file.getParentFile() != null && !file.getParentFile().exists()) {
                //noinspection ResultOfMethodCallIgnored
                file.getParentFile().mkdirs();
            }
            if (!file.createNewFile() && !file.exists()) {
                throw new IOException("Cannot create file: " + file.getAbsolutePath());
            }
        }

        @Override
        public void mkdir() throws IOException {
            ensureOpen();
            if (!file.mkdirs() && !file.isDirectory()) {
                throw new IOException("Cannot create directory: " + file.getAbsolutePath());
            }
        }

        @Override
        public boolean exists() {
            return file.exists();
        }

        @Override
        public boolean isDirectory() {
            return file.isDirectory();
        }

        @Override
        public void delete() throws IOException {
            ensureOpen();
            if (!file.exists()) {
                throw new IOException("Target does not exist: " + file.getAbsolutePath());
            }
            if (!file.delete()) {
                throw new IOException("Cannot delete target: " + file.getAbsolutePath());
            }
        }

        @Override
        public Enumeration<String> list() throws IOException {
            return list("*", false);
        }

        @Override
        public Enumeration<String> list(String filter, boolean includeHidden) throws IOException {
            ensureOpen();
            Vector<String> entries = new Vector<String>();
            if (!file.exists() || !file.isDirectory()) {
                return entries.elements();
            }
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    if (!includeHidden && child.isHidden()) {
                        continue;
                    }
                    String name = child.isDirectory() ? child.getName() + "/" : child.getName();
                    if (matchesFilter(child.getName(), filter)) {
                        entries.addElement(name);
                    }
                }
            }
            return entries.elements();
        }

        private boolean matchesFilter(String name, String filter) {
            if (filter == null || filter.trim().isEmpty() || "*".equals(filter.trim())) {
                return true;
            }
            String regex = "\\Q" + filter.trim().replace("*", "\\E.*\\Q").replace("?", "\\E.\\Q") + "\\E";
            return name.matches(regex);
        }

        @Override
        public void rename(String newName) throws IOException {
            ensureOpen();
            if (newName == null || newName.trim().isEmpty()) {
                throw new IllegalArgumentException("newName is null or empty");
            }
            String cleanName = newName.endsWith("/") ? newName.substring(0, newName.length() - 1) : newName;
            File parent = file.getParentFile();
            if (parent == null) {
                throw new IOException("Parent directory is null");
            }
            File dest = new File(parent, cleanName);
            if (!file.renameTo(dest)) {
                throw new IOException("Rename failed to: " + dest.getAbsolutePath());
            }
        }

        @Override
        public void truncate(long byteOffset) throws IOException {
            ensureOpen();
            if (byteOffset < 0L) {
                throw new IllegalArgumentException("Negative byteOffset");
            }
            try (java.io.RandomAccessFile raf = new java.io.RandomAccessFile(file, "rw")) {
                raf.setLength(byteOffset);
            }
        }

        @Override
        public void setFileConnection(String fileName) throws IOException {
            ensureOpen();
            throw new IOException("setFileConnection is not supported");
        }

        @Override
        public String getName() {
            String n = file.getName();
            return file.isDirectory() && !n.endsWith("/") ? n + "/" : n;
        }

        @Override
        public String getPath() {
            String p = file.getAbsolutePath().replace('\\', '/');
            return file.isDirectory() && !p.endsWith("/") ? p + "/" : p;
        }

        @Override
        public String getURL() {
            return rawUrl;
        }

        @Override
        public long lastModified() {
            return file.lastModified();
        }

        @Override
        public void close() throws IOException {
            closed = true;
        }

        private void ensureOpen() throws IOException {
            if (closed) {
                throw new IOException("Connection is closed");
            }
        }
    }
}
