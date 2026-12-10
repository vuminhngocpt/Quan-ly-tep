package javax.microedition.io;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.net.URLDecoder;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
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
            String sharedDir = System.getProperty("j2me.shared.dir");
            File fallback = (sharedDir != null && !sharedDir.trim().isEmpty())
                    ? new File(sharedDir.trim())
                    : new File(System.getProperty("java.io.tmpdir", "/tmp"), "j2me_storage");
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
        File sdcardDir = new File(base, "SDCard");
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
        String lower = trimmed.toLowerCase(Locale.US);

        if (lower.startsWith("file://")) {
            File target = resolveFileUri(trimmed);
            if (mode == WRITE || mode == READ_WRITE) {
                if (target.getParentFile() != null && !target.getParentFile().exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    target.getParentFile().mkdirs();
                }
            }
            return new LocalFileConnection(target, trimmed, mode);
        }

        if (lower.startsWith("http://") || lower.startsWith("https://")) {
            return new NetHttpConnection(trimmed, mode, timeouts);
        }

        throw new ConnectionNotFoundException("Unsupported connection scheme: " + trimmed);
    }

    private static File resolveFileUri(String uriStr) throws IOException {
        File base = getRootStorageDir();
        ensureDefaultRootDirs(base);
        File sdcardRoot = new File(base, "SDCard").getCanonicalFile();

        try {
            String withoutScheme = uriStr.substring("file://".length());
            if (withoutScheme.isEmpty() || "/".equals(withoutScheme)) {
                return sdcardRoot;
            }

            String decoded = URLDecoder.decode(withoutScheme, "UTF-8");
            while (decoded.startsWith("/")) {
                decoded = decoded.substring(1);
            }
            if (decoded.isEmpty()) {
                return sdcardRoot;
            }

            // Hỗ trợ chuẩn hóa các gốc thường gặp của J2ME FileConnection như SDCard/... hoặc localhost/SDCard/...
            String normalized = decoded.replace('\\', '/');
            if (normalized.toLowerCase(Locale.US).startsWith("localhost/")) {
                normalized = normalized.substring("localhost/".length());
            }

            File resolved;
            String lowerNorm = normalized.toLowerCase(Locale.US);
            if ("sdcard".equals(lowerNorm)) {
                resolved = sdcardRoot;
            } else if (lowerNorm.startsWith("sdcard/")) {
                String rest = normalized.substring("sdcard/".length());
                resolved = rest.isEmpty() ? sdcardRoot : new File(sdcardRoot, rest).getCanonicalFile();
            } else {
                // Thử parse URI để kiểm tra tính hợp lệ, sau đó ánh xạ vào thư mục gốc của emulator
                URI.create("file:///" + normalized.replace(" ", "%20"));
                resolved = new File(base, normalized).getCanonicalFile();
            }

            checkWithinBase(base, resolved, uriStr);
            return resolved;
        } catch (IllegalArgumentException e) {
            throw new IOException("Invalid file URI: " + uriStr, e);
        }
    }

    private static void checkWithinBase(File base, File resolved, String uriStr) throws IOException {
        File canonicalBase = base.getCanonicalFile();
        String basePath = canonicalBase.getPath();
        String prefix = basePath.endsWith(File.separator) ? basePath : basePath + File.separator;
        String resolvedPath = resolved.getPath();
        if (!resolvedPath.equals(basePath) && !resolvedPath.startsWith(prefix)) {
            throw new SecurityException("Path traversal blocked: " + uriStr);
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
        if (c instanceof InputConnection) {
            return ((InputConnection) c).openInputStream();
        }
        if (c instanceof ContentConnection) {
            return ((ContentConnection) c).openInputStream();
        }
        try {
            c.close();
        } catch (IOException ignored) {
        }
        throw new IOException("Stream input not supported for: " + name);
    }

    public static OutputStream openOutputStream(String name) throws IOException {
        Connection c = open(name, WRITE, false);
        if (c instanceof OutputConnection) {
            return ((OutputConnection) c).openOutputStream();
        }
        if (c instanceof ContentConnection) {
            return ((ContentConnection) c).openOutputStream();
        }
        try {
            c.close();
        } catch (IOException ignored) {
        }
        throw new IOException("Stream output not supported for: " + name);
    }

    private static final class NetHttpConnection implements HttpConnection {
        private final String urlStr;
        private final int mode;
        private final HttpURLConnection conn;
        private final Map<String, String> requestProps = new HashMap<>();
        private String method = GET;
        private boolean connected = false;
        private volatile boolean closed = false;

        NetHttpConnection(String urlStr, int mode, boolean timeouts) throws IOException {
            this.urlStr = urlStr;
            this.mode = mode;
            URL url = new URL(urlStr);
            this.conn = (HttpURLConnection) url.openConnection();
            this.conn.setConnectTimeout(timeouts ? 15000 : 10000);
            this.conn.setReadTimeout(timeouts ? 20000 : 15000);
            this.conn.setInstanceFollowRedirects(true);
            this.conn.setDoInput(true);
        }

        private void ensureOpen() throws IOException {
            if (closed) {
                throw new ConnectionClosedException("HttpConnection is closed");
            }
        }

        private void connectIfNeeded() throws IOException {
            ensureOpen();
            if (!connected) {
                conn.setRequestMethod(method);
                for (Map.Entry<String, String> entry : requestProps.entrySet()) {
                    conn.setRequestProperty(entry.getKey(), entry.getValue());
                }
                if (POST.equalsIgnoreCase(method) || mode == WRITE || mode == READ_WRITE) {
                    if (POST.equalsIgnoreCase(method)) {
                        conn.setDoOutput(true);
                    }
                }
                conn.connect();
                connected = true;
            }
        }

        @Override
        public String getURL() {
            return urlStr;
        }

        @Override
        public String getProtocol() {
            return conn.getURL().getProtocol();
        }

        @Override
        public String getHost() {
            return conn.getURL().getHost();
        }

        @Override
        public String getFile() {
            return conn.getURL().getFile();
        }

        @Override
        public String getRef() {
            return conn.getURL().getRef();
        }

        @Override
        public String getQuery() {
            return conn.getURL().getQuery();
        }

        @Override
        public int getPort() {
            int p = conn.getURL().getPort();
            return p > 0 ? p : conn.getURL().getDefaultPort();
        }

        @Override
        public String getRequestMethod() {
            return method;
        }

        @Override
        public void setRequestMethod(String method) throws IOException {
            ensureOpen();
            if (connected) {
                throw new IOException("Cannot change request method after connect");
            }
            if (method == null || method.trim().isEmpty()) {
                throw new IOException("Invalid HTTP method");
            }
            this.method = method.trim().toUpperCase(Locale.US);
        }

        @Override
        public String getRequestProperty(String key) {
            return key != null ? requestProps.get(key) : null;
        }

        @Override
        public void setRequestProperty(String key, String value) throws IOException {
            ensureOpen();
            if (connected) {
                throw new IOException("Cannot set request property after connect");
            }
            if (key != null && value != null) {
                requestProps.put(key, value);
            }
        }

        @Override
        public int getResponseCode() throws IOException {
            connectIfNeeded();
            return conn.getResponseCode();
        }

        @Override
        public String getResponseMessage() throws IOException {
            connectIfNeeded();
            return conn.getResponseMessage();
        }

        @Override
        public long getExpiration() throws IOException {
            connectIfNeeded();
            return conn.getExpiration();
        }

        @Override
        public long getDate() throws IOException {
            connectIfNeeded();
            return conn.getDate();
        }

        @Override
        public long getLastModified() throws IOException {
            connectIfNeeded();
            return conn.getLastModified();
        }

        @Override
        public String getHeaderField(String name) throws IOException {
            connectIfNeeded();
            return conn.getHeaderField(name);
        }

        @Override
        public String getHeaderFieldInt(String name, int def) throws IOException {
            String val = getHeaderField(name);
            return val != null ? val : Integer.toString(def);
        }

        @Override
        public long getHeaderFieldDate(String name, long def) throws IOException {
            connectIfNeeded();
            return conn.getHeaderFieldDate(name, def);
        }

        @Override
        public String getHeaderField(int n) throws IOException {
            connectIfNeeded();
            return conn.getHeaderField(n);
        }

        @Override
        public String getHeaderFieldKey(int n) throws IOException {
            connectIfNeeded();
            return conn.getHeaderFieldKey(n);
        }

        @Override
        public String getType() {
            return conn.getContentType();
        }

        @Override
        public String getEncoding() {
            return conn.getContentEncoding();
        }

        @Override
        public long getLength() {
            return conn.getContentLengthLong();
        }

        @Override
        public InputStream openInputStream() throws IOException {
            connectIfNeeded();
            try {
                return conn.getInputStream();
            } catch (IOException e) {
                InputStream err = conn.getErrorStream();
                if (err != null) return err;
                throw e;
            }
        }

        @Override
        public DataInputStream openDataInputStream() throws IOException {
            return new DataInputStream(openInputStream());
        }

        @Override
        public OutputStream openOutputStream() throws IOException {
            ensureOpen();
            if (connected) {
                throw new IOException("Already connected");
            }
            if (GET.equalsIgnoreCase(method)) {
                method = POST;
            }
            conn.setDoOutput(true);
            conn.setRequestMethod(method);
            for (Map.Entry<String, String> entry : requestProps.entrySet()) {
                conn.setRequestProperty(entry.getKey(), entry.getValue());
            }
            connected = true;
            return conn.getOutputStream();
        }

        @Override
        public DataOutputStream openDataOutputStream() throws IOException {
            return new DataOutputStream(openOutputStream());
        }

        @Override
        public void close() throws IOException {
            if (!closed) {
                closed = true;
                conn.disconnect();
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
            if (!parent.exists()) {
                //noinspection ResultOfMethodCallIgnored
                parent.mkdirs();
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
            try (RandomAccessFile raf = new RandomAccessFile(file, "rw")) {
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
                throw new ConnectionClosedException("Connection is closed");
            }
        }
    }
}
