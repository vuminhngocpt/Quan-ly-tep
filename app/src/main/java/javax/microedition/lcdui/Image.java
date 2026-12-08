package javax.microedition.lcdui;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import java.io.IOException;
import java.io.InputStream;

public class Image {
    private Bitmap bitmap;

    private Image(Bitmap bitmap) {
        this.bitmap = bitmap;
    }

    public static Image createImage(int width, int height) {
        int w = Math.max(1, width);
        int h = Math.max(1, height);
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        return new Image(bmp);
    }

    private static InputStream openResourceStream(String name) {
        String withSlash = name.startsWith("/") ? name : "/" + name;
        String withoutSlash = name.startsWith("/") ? name.substring(1) : name;

        ClassLoader contextLoader = null;
        try {
            contextLoader = Thread.currentThread().getContextClassLoader();
        } catch (Throwable ignored) {
        }

        ClassLoader imgLoader = null;
        try {
            imgLoader = Image.class.getClassLoader();
        } catch (Throwable ignored) {
        }

        String[] candidates = {withSlash, withoutSlash};
        for (String path : candidates) {
            if (path.isEmpty()) continue;

            if (contextLoader != null) {
                try {
                    InputStream is = contextLoader.getResourceAsStream(withoutSlash);
                    if (is != null) return is;
                } catch (Throwable ignored) {
                }
            }

            if (imgLoader != null) {
                try {
                    InputStream is = imgLoader.getResourceAsStream(withoutSlash);
                    if (is != null) return is;
                } catch (Throwable ignored) {
                }
            }

            try {
                InputStream is = Image.class.getResourceAsStream(path);
                if (is != null) return is;
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    public static Image createImage(String name) throws IOException {
        if (name == null || name.trim().isEmpty()) {
            throw new IOException("Image name is null or empty");
        }
        InputStream is = openResourceStream(name.trim());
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
        if (safeLen <= 0) {
            return createImage(1, 1);
        }
        Bitmap bmp = BitmapFactory.decodeByteArray(imageData, safeOffset, safeLen);
        if (bmp == null) {
            return createImage(1, 1);
        }
        return new Image(bmp);
    }

    public static Image createImage(Image source) {
        if (source == null || source.bitmap == null || source.bitmap.isRecycled()) {
            return createImage(1, 1);
        }
        Bitmap copy = source.bitmap.copy(Bitmap.Config.ARGB_8888, true);
        return new Image(copy != null ? copy : createImage(1, 1).bitmap);
    }

    public int getWidth() {
        return (bitmap != null && !bitmap.isRecycled()) ? bitmap.getWidth() : 0;
    }

    public int getHeight() {
        return (bitmap != null && !bitmap.isRecycled()) ? bitmap.getHeight() : 0;
    }

    public boolean isMutable() {
        return bitmap != null && !bitmap.isRecycled() && bitmap.isMutable();
    }

    public synchronized Graphics getGraphics() {
        Bitmap target = bitmap;
        if (target == null || target.isRecycled() || !target.isMutable()) {
            Bitmap copied = (target != null && !target.isRecycled())
                    ? target.copy(Bitmap.Config.ARGB_8888, true)
                    : null;
            target = (copied != null) ? copied : Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
            this.bitmap = target;
        }
        return new Graphics(target);
    }

    public Bitmap getBitmap() {
        return bitmap;
    }
}
