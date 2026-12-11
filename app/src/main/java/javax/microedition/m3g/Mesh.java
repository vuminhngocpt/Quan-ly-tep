package javax.microedition.m3g;

import java.util.ArrayList;
import java.util.List;

public class Mesh extends Node {
    private final List<Appearance> appearances = new ArrayList<Appearance>();
    private Object vertexBuffer;
    private final List<Object> submeshes = new ArrayList<Object>();

    public Mesh() {
    }

    public Mesh(Object vertices, Object submesh, Appearance appearance) {
        this.vertexBuffer = vertices;
        if (submesh != null) {
            this.submeshes.add(submesh);
            this.appearances.add(appearance);
        }
    }

    public Mesh(Object vertices, Object[] submeshArray, Appearance[] appearanceArray) {
        this.vertexBuffer = vertices;
        if (submeshArray != null) {
            for (int i = 0; i < submeshArray.length; i++) {
                this.submeshes.add(submeshArray[i]);
                Appearance app = (appearanceArray != null && i < appearanceArray.length)
                        ? appearanceArray[i]
                        : null;
                this.appearances.add(app);
            }
        }
    }

    public Object getVertexBuffer() {
        return vertexBuffer;
    }

    public Object getIndexBuffer(int index) {
        if (index < 0 || index >= submeshes.size()) {
            throw new IndexOutOfBoundsException("Submesh index out of range: " + index);
        }
        return submeshes.get(index);
    }

    public int getSubmeshCount() {
        return submeshes.size();
    }

    public void setAppearance(int index, Appearance appearance) {
        if (index < 0) {
            throw new IndexOutOfBoundsException("Submesh index must be >= 0");
        }
        while (appearances.size() <= index) {
            appearances.add(null);
        }
        appearances.set(index, appearance);
    }

    public Appearance getAppearance(int index) {
        if (index < 0 || index >= appearances.size()) {
            return null;
        }
        return appearances.get(index);
    }
}
