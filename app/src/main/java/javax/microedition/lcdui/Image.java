package javax.microedition.lcdui;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

public class Image {
    private final Bitmap bitmap;
    private final boolean mutable;

    private Image(Bitmap bitmap, boolean mutable) {
        this.bitmap = bitmap;
        this.mutable = mutable;
    }

    public static Image createImage(int width, int height) {
        int w = Math.max(1, width);
        int h = Math.max(1, height);
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        return new Image(bmp, true);
    }

    public static Image createImage(String name) throws IOException {
        if (name == null) {
            throw new NullPointerException("Image resource name is null");
        }
        String normalized = name.startsWith("/") ? name.substring(1) : name;
        InputStream in = Image.class.getClassLoader() != null
                ? Image.class.getClassLoader().getResourceAsStream(normalized)
                : null;
        if (in == null) {
            in = Thread.currentThread().getContextClassLoader() != null
                    ? Thread.currentThread().getContextClassLoader().getResourceAsStream(normalized)
                    : null;
        }
        if (in == null) {
            throw new IOException("Image resource not found: " + name);
        }
        try {
            return createImage(in);
        } finally {
            try {
                in.close();
            } catch (IOException ignored) {
            }
        }
    }

    public static Image createImage(InputStream stream) throws IOException {
        if (stream == null) {
            throw new NullPointerException("InputStream is null");
        }
        byte[] data = readAllBytes(stream);
        if (data.length == 0) {
            throw new IOException("Empty image stream");
        }
        return createImage(data, 0, data.length);
    }

    public static Image createImage(byte[] imageData, int imageOffset, int imageLength) {
        if (imageData == null) {
            throw new NullPointerException("imageData is null");
        }
        if (imageOffset < 0 || imageLength < 0 || imageOffset + imageLength > imageData.length) {
            throw new ArrayIndexOutOfBoundsException("Invalid image buffer range");
        }
        Bitmap decoded = BitmapFactory.decodeByteArray(imageData, imageOffset, imageLength);
        if (decoded == null) {
            throw new IllegalArgumentException("Failed to decode image bytes");
        }
        Bitmap argb = decoded.getConfig() == Bitmap.Config.ARGB_8888 && decoded.isMutable()
                ? decoded
                : decoded.copy(Bitmap.Config.ARGB_8888, true);
        if (argb != decoded && !decoded.isRecycled()) {
            decoded.recycle();
        }
        return new Image(argb, false);
    }

    public static Image createImage(Image source) {
        if (source == null || source.bitmap == null || source.bitmap.isRecycled()) {
            throw new NullPointerException("Source image is null or recycled");
        }
        Bitmap copy = source.bitmap.copy(Bitmap.Config.ARGB_8888, false);
        return new Image(copy, false);
    }

    public static Image createRGBImage(int[] rgb, int width, int height, boolean processAlpha) {
        if (rgb == null) {
            throw new NullPointerException("rgb array is null");
        }
        int w = Math.max(1, width);
        int h = Math.max(1, height);
        int needed = w * h;
        int[] pixels = new int[needed];
        int copyCount = Math.min(rgb.length, needed);
        for (int i = 0; i < copyCount; i++) {
            int px = rgb[i];
            pixels[i] = processAlpha ? px : (0xFF000000 | px);
        }
        Bitmap bmp = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888);
        return new Image(bmp, false);
    }

    public void getRGB(int[] rgbData, int offset, int scanlength, int x, int y, int width, int height) {
        if (rgbData == null) {
            throw new NullPointerException("rgbData is null");
        }
        if (width <= 0 || height <= 0) {
            return;
        }
        if (bitmap == null || bitmap.isRecycled()) {
            return;
        }

        int bmpW = bitmap.getWidth();
        int bmpH = bitmap.getHeight();
        int safeX = Math.max(0, Math.min(x, bmpW));
        int safeY = Math.max(0, Math.min(y, bmpH));
        int safeW = Math.min(width, bmpW - safeX);
        int safeH = Math.min(height, bmpH - safeY);
        if (safeW <= 0 || safeH <= 0) {
            return;
        }

        int step = scanlength != 0 ? scanlength : safeW;
        int[] temp = new int[safeW * safeH];
        bitmap.getPixels(temp, 0, safeW, safeX, safeY, safeW, safeH);

        for (int row = 0; row < safeH; row++) {
            int dstRowStart = offset + row * step;
            int srcRowStart = row * safeW;
            for (int col = 0; col < safeW; col++) {
                int dstIdx = dstRowStart + col;
                if (dstIdx >= 0 && dstIdx < rgbData.length) {
                    rgbData[dstIdx] = temp[srcRowStart + col];
                }
            }
        }
    }

    public Graphics getGraphics() {
        if (!mutable) {
            throw new IllegalStateException("Immutable Image does not have a Graphics context");
        }
        return new Graphics(new android.graphics.Canvas(bitmap));
    }

    public int getWidth() {
        return bitmap != null && !bitmap.isRecycled() ? bitmap.getWidth() : 0;
    }

    public int getHeight() {
        return bitmap != null && !bitmap.isRecycled() ? bitmap.getHeight() : 0;
    }

    public boolean isMutable() {
        return mutable;
    }

    public Bitmap getAndroidBitmap() {
        return bitmap;
    }

    public Bitmap getBitmap() {
        return bitmap;
    }

    private static byte[] readAllBytes(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) != -1) {
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }
}
