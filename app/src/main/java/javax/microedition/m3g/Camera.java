package javax.microedition.m3g;

public class Camera extends Node {
    public static final int GENERIC = 48;
    public static final int PARALLEL = 49;
    public static final int PERSPECTIVE = 50;

    private int projectionType = GENERIC;
    private float fovy = 45.0f;
    private float height = 1.0f;
    private float aspectRatio = 1.0f;
    private float near = 0.1f;
    private float far = 100.0f;

    public Camera() {
    }

    public void setPerspective(float fovy, float aspectRatio, float near, float far) {
        if (fovy <= 0f || aspectRatio <= 0f || near <= 0f || far <= near) {
            throw new IllegalArgumentException("Invalid perspective parameters");
        }
        this.projectionType = PERSPECTIVE;
        this.fovy = fovy;
        this.aspectRatio = aspectRatio;
        this.near = near;
        this.far = far;
    }

    public void setParallel(float height, float aspectRatio, float near, float far) {
        if (height <= 0f || aspectRatio <= 0f || near <= 0f || far <= near) {
            throw new IllegalArgumentException("Invalid parallel parameters");
        }
        this.projectionType = PARALLEL;
        this.height = height;
        this.aspectRatio = aspectRatio;
        this.near = near;
        this.far = far;
    }

    public void setGeneric(Transform transform) {
        if (transform == null) {
            throw new NullPointerException("transform must not be null");
        }
        this.projectionType = GENERIC;
    }

    public int getProjection(float[] params) {
        if (params != null) {
            if (params.length < 4) {
                throw new IllegalArgumentException("params must have length >= 4");
            }
            if (projectionType == PERSPECTIVE) {
                params[0] = fovy;
                params[1] = aspectRatio;
                params[2] = near;
                params[3] = far;
            } else if (projectionType == PARALLEL) {
                params[0] = height;
                params[1] = aspectRatio;
                params[2] = near;
                params[3] = far;
            }
        }
        return projectionType;
    }

    public int getProjection(Transform transform) {
        if (transform != null) {
            transform.setIdentity();
        }
        return projectionType;
    }
}
