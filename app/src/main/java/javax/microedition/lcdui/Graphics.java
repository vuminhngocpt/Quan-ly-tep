package javax.microedition.lcdui;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;

public class Graphics {
    public static final int HCENTER = 1;
    public static final int VCENTER = 2;
    public static final int LEFT = 4;
    public static final int RIGHT = 8;
    public static final int TOP = 16;
    public static final int BOTTOM = 32;
    public static final int BASELINE = 64;

    public static final int SOLID = 0;
    public static final int DOTTED = 1;

    private final Canvas canvas;
    private final Paint paint;
    private int currentColor = 0x00000000;
    private int strokeStyle = SOLID;

    public Graphics(Canvas canvas) {
        this.canvas = canvas;
        this.paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        this.paint.setTextSize(14f);
        setColor(0x00000000);
    }

    public Canvas getAndroidCanvas() {
        return canvas;
    }

    public void setColor(int rgb) {
        this.currentColor = rgb & 0x00FFFFFF;
        paint.setColor(0xFF000000 | this.currentColor);
    }

    public void setColor(int red, int green, int blue) {
        int r = Math.max(0, Math.min(255, red));
        int g = Math.max(0, Math.min(255, green));
        int b = Math.max(0, Math.min(255, blue));
        setColor((r << 16) | (g << 8) | b);
    }

    public int getColor() {
        return currentColor;
    }

    public void setStrokeStyle(int style) {
        this.strokeStyle = style;
    }

    public int getStrokeStyle() {
        return strokeStyle;
    }

    public void drawLine(int x1, int y1, int x2, int y2) {
        paint.setStyle(Paint.Style.STROKE);
        canvas.drawLine(x1, y1, x2, y2, paint);
    }

    public void drawRect(int x, int y, int width, int height) {
        paint.setStyle(Paint.Style.STROKE);
        canvas.drawRect(x, y, x + width, y + height, paint);
    }

    public void fillRect(int x, int y, int width, int height) {
        paint.setStyle(Paint.Style.FILL);
        canvas.drawRect(x, y, x + width, y + height, paint);
    }

    public void drawRoundRect(int x, int y, int width, int height, int arcWidth, int arcHeight) {
        paint.setStyle(Paint.Style.STROKE);
        canvas.drawRoundRect(new RectF(x, y, x + width, y + height), arcWidth / 2f, arcHeight / 2f, paint);
    }

    public void fillRoundRect(int x, int y, int width, int height, int arcWidth, int arcHeight) {
        paint.setStyle(Paint.Style.FILL);
        canvas.drawRoundRect(new RectF(x, y, x + width, y + height), arcWidth / 2f, arcHeight / 2f, paint);
    }

    public void drawString(String str, int x, int y, int anchor) {
        if (str == null) return;
        paint.setStyle(Paint.Style.FILL);
        float drawX = x;
        float drawY = y;

        if ((anchor & RIGHT) != 0) {
            drawX -= paint.measureText(str);
        } else if ((anchor & HCENTER) != 0) {
            drawX -= paint.measureText(str) / 2f;
        }

        Paint.FontMetrics fm = paint.getFontMetrics();
        if ((anchor & TOP) != 0) {
            drawY -= fm.ascent;
        } else if ((anchor & BOTTOM) != 0) {
            drawY -= fm.descent;
        } else if ((anchor & VCENTER) != 0) {
            drawY -= (fm.ascent + fm.descent) / 2f;
        }

        canvas.drawText(str, drawX, drawY, paint);
    }

    public void drawImage(Bitmap img, int x, int y, int anchor) {
        if (img == null || img.isRecycled()) return;
        float drawX = x;
        float drawY = y;
        if ((anchor & RIGHT) != 0) {
            drawX -= img.getWidth();
        } else if ((anchor & HCENTER) != 0) {
            drawX -= img.getWidth() / 2f;
        }
        if ((anchor & BOTTOM) != 0) {
            drawY -= img.getHeight();
        } else if ((anchor & VCENTER) != 0) {
            drawY -= img.getHeight() / 2f;
        }
        canvas.drawBitmap(img, drawX, drawY, paint);
    }

    public void clipRect(int x, int y, int width, int height) {
        canvas.clipRect(new Rect(x, y, x + width, y + height));
    }

    public void setClip(int x, int y, int width, int height) {
        canvas.save();
        canvas.clipRect(new Rect(x, y, x + width, y + height));
    }
}
