package javax.microedition.m3g;

public abstract class Transformable extends Object3D {
    private final float[] translation = new float[3];
    private final float[] scale = new float[] { 1f, 1f, 1f };
    private final float[] orientation = new float[4];

    protected Transformable() {
    }

    public void setTranslation(float tx, float ty, float tz) {
        translation[0] = tx;
        translation[1] = ty;
        translation[2] = tz;
    }

    public void translate(float tx, float ty, float tz) {
        translation[0] += tx;
        translation[1] += ty;
        translation[2] += tz;
    }

    public void getTranslation(float[] xyz) {
        if (xyz == null || xyz.length < 3) {
            throw new IllegalArgumentException("xyz must have length >= 3");
        }
        System.arraycopy(translation, 0, xyz, 0, 3);
    }

    public void setScale(float sx, float sy, float sz) {
        scale[0] = sx;
        scale[1] = sy;
        scale[2] = sz;
    }

    public void scale(float sx, float sy, float sz) {
        scale[0] *= sx;
        scale[1] *= sy;
        scale[2] *= sz;
    }

    public void getScale(float[] xyz) {
        if (xyz == null || xyz.length < 3) {
            throw new IllegalArgumentException("xyz must have length >= 3");
        }
        System.arraycopy(scale, 0, xyz, 0, 3);
    }

    public void setOrientation(float angle, float ax, float ay, float az) {
        orientation[0] = angle;
        orientation[1] = ax;
        orientation[2] = ay;
        orientation[3] = az;
    }

    public void getOrientation(float[] angleAxis) {
        if (angleAxis == null || angleAxis.length < 4) {
            throw new IllegalArgumentException("angleAxis must have length >= 4");
        }
        System.arraycopy(orientation, 0, angleAxis, 0, 4);
    }
}
