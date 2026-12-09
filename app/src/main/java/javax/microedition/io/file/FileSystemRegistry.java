package javax.microedition.io.file;

import java.util.Collections;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.Set;
import java.util.Vector;

public class FileSystemRegistry {
    private static final Set<Object> LISTENERS =
            Collections.synchronizedSet(new HashSet<Object>());

    private FileSystemRegistry() {
    }

    public static Enumeration<String> listRoots() {
        Vector<String> roots = new Vector<String>();
        roots.addElement("sdcard/");
        return roots.elements();
    }

    public static boolean addFileSystemListener(Object listener) {
        if (listener == null) {
            throw new NullPointerException("FileSystemListener must not be null");
        }
        return LISTENERS.add(listener);
    }

    public static boolean removeFileSystemListener(Object listener) {
        if (listener == null) {
            throw new NullPointerException("FileSystemListener must not be null");
        }
        return LISTENERS.remove(listener);
    }
}
