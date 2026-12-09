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
        }
    }

    public static File getRootStorageDir() {
        if (rootStorageDir == null) {
            File fallback = new File(System.getProperty("java.io.tmpdir", "/tmp"), "j2me_storage");
            if (!fallback.exists()) {
                //noinspection ResultOfMethodCallIgnored
                fallback.mkdirs();
            }
            rootStorageDir = fallback;
        }
        return rootStorageDir;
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
            if (target.getParentFile() != null && !target.getParentFile().exists()) {
                //noinspection ResultOfMethodCallIgnored
                target.getParentFile().mkdirs();
            }
            return new LocalFileConnection(target, mode);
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
            if (!resolved.getPath().startsWith(canonicalBase.getPath())) {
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

    private static final class LocalFileConnection implements StreamConnection {
        private final File file;
        private final int mode;
        private boolean closed = false;

        LocalFileConnection(File file, int mode) {
            this.file = file;
            this.mode = mode;
        }

        public File getFile() {
            return file;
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
        public DataOutputStream openDataOutputStream() throws IOException {
            return new DataOutputStream(openOutputStream());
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
