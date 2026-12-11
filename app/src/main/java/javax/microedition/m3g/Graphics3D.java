package javax.microedition.m3g;

import java.util.Hashtable;

public class Graphics3D {
    public static final int ANTIALIAS = 2;
    public static final int DITHER = 4;
    public static final int TRUE_COLOR = 8;
    public static final int OVERWRITE = 16;

    private static final Graphics3D INSTANCE = new Graphics3D();
    private Object target;
    private boolean depthBufferEnabled = true;
    private int hints = 0;

    private Graphics3D() {
    }

    public static Graphics3D getInstance() {
        return INSTANCE;
    }

    public void bindTarget(Object target) {
        bindTarget(target, true, 0);
    }

    public void bindTarget(Object target, boolean depthBuffer, int hints) {
        if (target == null) {
            throw new NullPointerException("target must not be null");
        }
        this.target = target;
        this.depthBufferEnabled = depthBuffer;
        this.hints = hints;
    }

    public void releaseTarget() {
        this.target = null;
    }

    public Object getTarget() {
        return target;
    }

    public boolean isDepthBufferEnabled() {
        return depthBufferEnabled;
    }

    public int getHints() {
        return hints;
    }

    public void clear(Object background) {
    }

    public void render(World world) {
        if (world == null) {
            throw new NullPointerException("world must not be null");
        }
    }

    public void render(Node node, Transform scopeTransform) {
        if (node == null) {
            throw new NullPointerException("node must not be null");
        }
    }

    public Hashtable getProperties() {
        return new Hashtable();
    }
}
