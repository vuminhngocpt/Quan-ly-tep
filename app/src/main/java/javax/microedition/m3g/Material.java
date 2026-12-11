package javax.microedition.m3g;

public class Material extends Object3D {
    public static final int AMBIENT = 1024;
    public static final int DIFFUSE = 2048;
    public static final int EMISSIVE = 4096;
    public static final int SPECULAR = 8192;

    private int ambientColor = 0x00333333;
    private int diffuseColor = 0xFFCCCCCC;
    private int emissiveColor = 0x00000000;
    private int specularColor = 0x00000000;
    private float shininess = 0.0f;
    private boolean vertexColorTrackingEnabled = false;

    public Material() {
    }

    public void setColor(int target, int argb) {
        if (target == AMBIENT) {
            ambientColor = argb;
        } else if (target == DIFFUSE) {
            diffuseColor = argb;
        } else if (target == EMISSIVE) {
            emissiveColor = argb;
        } else if (target == SPECULAR) {
            specularColor = argb;
        } else {
            throw new IllegalArgumentException("Invalid material target: " + target);
        }
    }

    public int getColor(int target) {
        if (target == AMBIENT) {
            return ambientColor;
        }
        if (target == DIFFUSE) {
            return diffuseColor;
        }
        if (target == EMISSIVE) {
            return emissiveColor;
        }
        if (target == SPECULAR) {
            return specularColor;
        }
        throw new IllegalArgumentException("Invalid material target: " + target);
    }

    public void setShininess(float shininess) {
        if (shininess < 0.0f || shininess > 128.0f) {
            throw new IllegalArgumentException("shininess must be in [0, 128]");
        }
        this.shininess = shininess;
    }

    public float getShininess() {
        return shininess;
    }

    public void setVertexColorTrackingEnable(boolean enable) {
        this.vertexColorTrackingEnabled = enable;
    }

    public boolean isVertexColorTrackingEnabled() {
        return vertexColorTrackingEnabled;
    }
}
