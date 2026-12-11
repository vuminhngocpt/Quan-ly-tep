package javax.microedition.m3g;

public class Appearance extends Object3D {
    private Material material;
    private final Texture2D[] textures = new Texture2D[8];
    private int layer = 0;

    public Appearance() {
    }

    public void setMaterial(Material material) {
        this.material = material;
    }

    public Material getMaterial() {
        return material;
    }

    public void setTexture(int index, Texture2D texture) {
        if (index < 0 || index >= textures.length) {
            throw new IndexOutOfBoundsException("Texture unit out of range: " + index);
        }
        textures[index] = texture;
    }

    public Texture2D getTexture(int index) {
        if (index < 0 || index >= textures.length) {
            throw new IndexOutOfBoundsException("Texture unit out of range: " + index);
        }
        return textures[index];
    }

    public void setLayer(int layer) {
        this.layer = layer;
    }

    public int getLayer() {
        return layer;
    }
}
