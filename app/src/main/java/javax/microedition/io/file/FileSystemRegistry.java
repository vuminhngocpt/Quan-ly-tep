package javax.microedition.io.file;

import java.util.Collections;
import java.util.Enumeration;
import java.util.Vector;

public class FileSystemRegistry {
    private FileSystemRegistry() {
    }

    public static Enumeration<String> listRoots() {
        Vector<String> roots = new Vector<String>();
        roots.addElement("sdcard/");
        return Collections.enumeration(roots);
    }

    public static boolean addFileSystemListener(Object listener) {
        return false;
    }

    public static boolean removeFileSystemListener(Object listener) {
        return false;
    }
}
