package javax.microedition.m3g;

public abstract class Node extends Transformable {
    private boolean renderingEnabled = true;
    private boolean pickingEnabled = true;

    protected Node() {
    }

    public void setRenderingEnable(boolean enable) {
        this.renderingEnabled = enable;
    }

    public boolean isRenderingEnabled() {
        return renderingEnabled;
    }

    public void setPickingEnable(boolean enable) {
        this.pickingEnabled = enable;
    }

    public boolean isPickingEnabled() {
        return pickingEnabled;
    }
}
