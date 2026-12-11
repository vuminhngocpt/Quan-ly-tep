package javax.microedition.m3g;

public class Texture2D extends Transformable {
    public static final int FILTER_BASE_LEVEL = 208;
    public static final int FILTER_LINEAR = 209;
    public static final int FILTER_NEAREST = 210;

    public static final int FUNC_ADD = 224;
    public static final int FUNC_BLEND = 225;
    public static final int FUNC_DECAL = 226;
    public static final int FUNC_MODULATE = 227;
    public static final int FUNC_REPLACE = 228;

    public static final int WRAP_CLAMP = 240;
    public static final int WRAP_REPEAT = 241;

    private Image2D image;
    private int blending = FUNC_MODULATE;
    private int wrappingS = WRAP_REPEAT;
    private int wrappingT = WRAP_REPEAT;
    private int levelFilter = FILTER_BASE_LEVEL;
    private int imageFilter = FILTER_NEAREST;
    private int blendColor = 0x00000000;

    public Texture2D(Image2D image) {
        setImage(image);
    }

    public void setImage(Image2D image) {
        if (image == null) {
            throw new NullPointerException("image must not be null");
        }
        this.image = image;
    }

    public Image2D getImage() {
        return image;
    }

    public void setBlending(int func) {
        if (func < FUNC_ADD || func > FUNC_REPLACE) {
            throw new IllegalArgumentException("Invalid blending function: " + func);
        }
        this.blending = func;
    }

    public int getBlending() {
        return blending;
    }

    public void setWrapping(int wrapS, int wrapT) {
        if ((wrapS != WRAP_CLAMP && wrapS != WRAP_REPEAT) ||
                (wrapT != WRAP_CLAMP && wrapT != WRAP_REPEAT)) {
            throw new IllegalArgumentException("Invalid wrap mode");
        }
        this.wrappingS = wrapS;
        this.wrappingT = wrapT;
    }

    public int getWrappingS() {
        return wrappingS;
    }

    public int getWrappingT() {
        return wrappingT;
    }

    public void setFiltering(int levelFilter, int imageFilter) {
        if (levelFilter < FILTER_BASE_LEVEL || levelFilter > FILTER_NEAREST ||
                imageFilter < FILTER_BASE_LEVEL || imageFilter > FILTER_NEAREST) {
            throw new IllegalArgumentException("Invalid filter mode");
        }
        this.levelFilter = levelFilter;
        this.imageFilter = imageFilter;
    }

    public int getLevelFilter() {
        return levelFilter;
    }

    public int getImageFilter() {
        return imageFilter;
    }

    public void setBlendColor(int rgb) {
        this.blendColor = rgb & 0x00FFFFFF;
    }

    public int getBlendColor() {
        return blendColor;
    }
}
