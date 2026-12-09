package javax.microedition.io.file;

import java.util.Collections;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.Set;
import java.util.Vector;

public class FileSystemRegistry {
    private static final Set<FileSystemListener> LISTENERS =
            Collections.synchronizedSet(new HashSet<FileSystemListener>());

    private FileSystemRegistry() {
    }

    public static Enumeration<String> listRoots() {
        Vector<String> roots = new Vector<String>();
        roots.addElement("SDCard/");
        return roots.elements();
    }

    public static boolean addFileSystemListener(FileSystemListener listener) {
        if (listener == null) {
            throw new NullPointerException("FileSystemListener must not be null");
        }
        return LISTENERS.add(listener);
    }

    public static boolean removeFileSystemListener(FileSystemListener listener) {
        if (listener == null) {
            throw new NullPointerException("FileSystemListener must not be null");
        }
        return LISTENERS.remove(listener);
    }

    public static void notifyRootChanged(int state, String rootName) {
        FileSystemListener[] snapshot;
        synchronized (LISTENERS) {
            snapshot = LISTENERS.toArray(new FileSystemListener[0]);
        }
        for (FileSystemListener listener : snapshot) {
            if (listener == null) continue;
            try {
                listener.rootChanged(state, rootName);
            } catch (Throwable ignored) {
            }
        }
    }
}
