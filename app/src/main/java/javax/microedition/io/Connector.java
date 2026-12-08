package javax.microedition.io;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

public class Connector {
    public static final int READ = 1;
    public static final int WRITE = 2;
    public static final int READ_WRITE = 3;

    private Connector() {
    }

    public static Connection open(String name) throws IOException {
        return open(name, READ_WRITE, false);
    }

    public static Connection open(String name, int mode) throws IOException {
        return open(name, mode, false);
    }

    public static Connection open(String name, int mode, boolean timeouts) throws IOException {
        throw new IOException("Unsupported connection scheme in offline stub: " + name);
    }

    public static DataInputStream openDataInputStream(String name) throws IOException {
        return new DataInputStream(openInputStream(name));
    }

    public static DataOutputStream openDataOutputStream(String name) throws IOException {
        return new DataOutputStream(openOutputStream(name));
    }

    public static InputStream openInputStream(String name) throws IOException {
        Connection c = open(name, READ, false);
        if (c instanceof ContentConnection) {
            return ((ContentConnection) c).openInputStream();
        }
        throw new IOException("Stream input not supported for: " + name);
    }

    public static OutputStream openOutputStream(String name) throws IOException {
        Connection c = open(name, WRITE, false);
        if (c instanceof ContentConnection) {
            return ((ContentConnection) c).openOutputStream();
        }
        throw new IOException("Stream output not supported for: " + name);
    }
}
