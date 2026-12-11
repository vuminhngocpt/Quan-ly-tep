package javax.microedition.m3g;

public class Transform {
    private final float[] matrix = new float[16];

    public Transform() {
        setIdentity();
    }

    public Transform(Transform transform) {
        set(transform);
    }

    public void setIdentity() {
        for (int i = 0; i < 16; i++) {
            matrix[i] = 0f;
        }
        matrix[0] = 1f;
        matrix[5] = 1f;
        matrix[10] = 1f;
        matrix[15] = 1f;
    }

    public void set(Transform transform) {
        if (transform == null) {
            throw new NullPointerException("transform must not be null");
        }
        System.arraycopy(transform.matrix, 0, this.matrix, 0, 16);
    }

    public void set(float[] matrix) {
        if (matrix == null) {
            throw new NullPointerException("matrix must not be null");
        }
        if (matrix.length < 16) {
            throw new IllegalArgumentException("matrix must have at least 16 elements");
        }
        System.arraycopy(matrix, 0, this.matrix, 0, 16);
    }

    public void get(float[] matrix) {
        if (matrix == null) {
            throw new NullPointerException("matrix must not be null");
        }
        if (matrix.length < 16) {
            throw new IllegalArgumentException("matrix must have at least 16 elements");
        }
        System.arraycopy(this.matrix, 0, matrix, 0, 16);
    }

    public void postMultiply(Transform transform) {
        if (transform == null) {
            throw new NullPointerException("transform must not be null");
        }
        float[] a = this.matrix;
        float[] b = transform.matrix;
        float[] res = new float[16];
        for (int row = 0; row < 4; row++) {
            for (int col = 0; col < 4; col++) {
                res[row * 4 + col] =
                        a[row * 4] * b[col] +
                        a[row * 4 + 1] * b[4 + col] +
                        a[row * 4 + 2] * b[8 + col] +
                        a[row * 4 + 3] * b[12 + col];
            }
        }
        System.arraycopy(res, 0, this.matrix, 0, 16);
    }

    public void postTranslate(float tx, float ty, float tz) {
        matrix[3] += matrix[0] * tx + matrix[1] * ty + matrix[2] * tz;
        matrix[7] += matrix[4] * tx + matrix[5] * ty + matrix[6] * tz;
        matrix[11] += matrix[8] * tx + matrix[9] * ty + matrix[10] * tz;
        matrix[15] += matrix[12] * tx + matrix[13] * ty + matrix[14] * tz;
    }

    public void postScale(float sx, float sy, float sz) {
        for (int row = 0; row < 4; row++) {
            int offset = row * 4;
            matrix[offset] *= sx;
            matrix[offset + 1] *= sy;
            matrix[offset + 2] *= sz;
        }
    }
}
