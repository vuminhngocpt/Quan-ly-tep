package javax.microedition.m3g;

public class World extends Group {
    private Camera activeCamera;

    public World() {
    }

    public void setActiveCamera(Camera camera) {
        this.activeCamera = camera;
    }

    public Camera getActiveCamera() {
        return activeCamera;
    }
}
