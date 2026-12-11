package javax.microedition.m3g;

import java.io.IOException;

public class Loader {
    private Loader() {
    }

    public static Object3D[] load(String name) throws IOException {
        if (name == null) {
            throw new NullPointerException("name must not be null");
        }
        return new Object3D[0];
    }

    public static Object3D[] load(byte[] data, int offset) throws IOException {
        if (data == null) {
            throw new NullPointerException("data must not be null");
        }
        if (offset < 0 || offset > data.length) {
            throw new IndexOutOfBoundsException("Invalid offset: " + offset);
        }
        return new Object3D[0];
    }
}
