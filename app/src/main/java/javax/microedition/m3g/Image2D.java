package javax.microedition.m3g;

public class Image2D extends Object3D {
    public static final int ALPHA = 96;
    public static final int LUMINANCE = 97;
    public static final int LUMINANCE_ALPHA = 98;
    public static final int RGB = 99;
    public static final int RGBA = 100;

    private final int format;
    private final int width;
    private final int height;
    private final boolean mutable;
    private byte[] data;

    public Image2D(int format, int width, int height) {
        validateFormat(format);
        validateDimensions(width, height);
        this.format = format;
        this.width = width;
        this.height = height;
        this.mutable = true;
        this.data = new byte[width * height * bytesPerPixel(format)];
    }

    public Image2D(int format, int width, int height, byte[] image) {
        validateFormat(format);
        validateDimensions(width, height);
        if (image == null) {
            throw new NullPointerException("image must not be null");
        }
        int expectedSize = width * height * bytesPerPixel(format);
        if (image.length < expectedSize) {
            throw new IllegalArgumentException("image array too small");
        }
        this.format = format;
        this.width = width;
        this.height = height;
        this.mutable = false;
        this.data = new byte[expectedSize];
        System.arraycopy(image, 0, this.data, 0, expectedSize);
    }

    public Image2D(int format, Object image) {
        validateFormat(format);
        this.format = format;
        this.width = 0;
        this.height = 0;
        this.mutable = false;
        this.data = new byte[0];
    }

    public boolean isMutable() {
        return mutable;
    }

    public int getFormat() {
        return format;
    }

    public int getWidth() {
        return width;
    }

    public int getHeight() {
        return height;
    }

    public void set(int x, int y, int width, int height, byte[] image) {
        if (!mutable) {
            throw new IllegalStateException("Image2D is immutable");
        }
        if (image == null) {
            throw new NullPointerException("image must not be null");
        }
        if (x < 0 || y < 0 || width <= 0 || height <= 0 ||
                x + width > this.width || y + height > this.height) {
            throw new IndexOutOfBoundsException("Invalid sub-image bounds");
        }
        int bpp = bytesPerPixel(format);
        int rowBytes = width * bpp;
        if (image.length < rowBytes * height) {
            throw new IllegalArgumentException("image array too small");
        }
        for (int row = 0; row < height; row++) {
            int srcOffset = row * rowBytes;
            int dstOffset = ((y + row) * this.width + x) * bpp;
            System.arraycopy(image, srcOffset, this.data, dstOffset, rowBytes);
        }
    }

    private static void validateFormat(int format) {
        if (format < ALPHA || format > RGBA) {
            throw new IllegalArgumentException("Invalid Image2D format: " + format);
        }
    }

    private static void validateDimensions(int width, int height) {
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("width and height must be > 0");
        }
    }

    private static int bytesPerPixel(int format) {
        switch (format) {
            case ALPHA:
            case LUMINANCE:
                return 1;
            case LUMINANCE_ALPHA:
                return 2;
            case RGB:
                return 3;
            case RGBA:
                return 4;
            default:
                throw new IllegalArgumentException("Invalid Image2D format: " + format);
        }
    }
}
