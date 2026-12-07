package javax.microedition.lcdui;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import java.io.IOException;
import java.io.InputStream;

public class Image {
    private final Bitmap bitmap;

    private Image(Bitmap bitmap) {
        this.bitmap = bitmap;
    }

    public static Image createImage(int width, int height) {
        int w = Math.max(1, width);
        int h = Math.max(1, height);
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        return new Image(bmp);
    }

    public static Image createImage(String name) throws IOException {
        if (name == null) {
            throw new IOException("Image name is null");
        }
        String normalized = name.startsWith("/") ? name : "/" + name;
        InputStream is = Image.class.getResourceAsStream(normalized);
        if (is == null) {
            is = Image.class.getResourceAsStream(name);
        }
        if (is == null) {
            throw new IOException("Resource not found: " + name);
        }
        try {
            return createImage(is);
        } finally {
            try {
                is.close();
            } catch (IOException ignored) {
            }
        }
    }

    public static Image createImage(InputStream stream) throws IOException {
        if (stream == null) {
            throw new IOException("InputStream is null");
        }
        Bitmap bmp = BitmapFactory.decodeStream(stream);
        if (bmp == null) {
            throw new IOException("Failed to decode image stream");
        }
        return new Image(bmp);
    }

    public static Image createImage(byte[] imageData, int imageOffset, int imageLength) {
        if (imageData == null || imageLength <= 0) {
            return createImage(1, 1);
        }
        int safeOffset = Math.max(0, Math.min(imageOffset, imageData.length));
        int safeLen = Math.max(0, Math.min(imageLength, imageData.length - safeOffset));
        Bitmap bmp = BitmapFactory.decodeByteArray(imageData, safeOffset, safeLen);
        if (bmp == null) {
            return createImage(1, 1);
        }
        return new Image(bmp);
    }

    public static Image createImage(Image source) {
        if (source == null || source.bitmap == null) {
            return createImage(1, 1);
        }
        Bitmap copy = source.bitmap.copy(Bitmap.Config.ARGB_8888, true);
        return new Image(copy != null ? copy : createImage(1, 1).bitmap);
    }

    public int getWidth() {
        return bitmap != null ? bitmap.getWidth() : 0;
    }

    public int getHeight() {
        return bitmap != null ? bitmap.getHeight() : 0;
    }

    public boolean isMutable() {
        return bitmap != null && bitmap.isMutable();
    }

    public Graphics getGraphics() {
        Bitmap target = bitmap;
        if (target == null || !target.isMutable()) {
            target = (bitmap != null ? bitmap.copy(Bitmap.Config.ARGB_8888, true) : null);
            if (target == null) {
                target = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
            }
        }
        return new Graphics(target);
    }

    public Bitmap getBitmap() {
        return bitmap;
    }
}
