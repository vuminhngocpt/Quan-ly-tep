package javax.microedition.lcdui;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;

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

    // Chuẩn transform tương thích Sprite.*
    public static final int TRANS_NONE = 0;
    public static final int TRANS_ROT90 = 5;
    public static final int TRANS_ROT180 = 3;
    public static final int TRANS_ROT270 = 6;
    public static final int TRANS_MIRROR = 2;
    public static final int TRANS_MIRROR_ROT90 = 7;
    public static final int TRANS_MIRROR_ROT180 = 1;
    public static final int TRANS_MIRROR_ROT270 = 4;

    private final Canvas canvas;
    private final Paint paint;
    private int currentColor = 0x00000000;
    private int strokeStyle = SOLID;
    private Font currentFont = Font.getDefaultFont();

    private int translateX = 0;
    private int translateY = 0;
    private int clipX = 0;
    private int clipY = 0;
    private int clipWidth;
    private int clipHeight;
    private final int baseSaveCount;

    public Graphics(Canvas canvas) {
        this.canvas = canvas;
        this.paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        this.paint.setTextSize(14f);
        this.clipWidth = (canvas != null && canvas.getWidth() > 0) ? canvas.getWidth() : 240;
        this.clipHeight = (canvas != null && canvas.getHeight() > 0) ? canvas.getHeight() : 320;
        this.baseSaveCount = canvas != null ? canvas.save() : 0;
        setColor(0x00000000);
        setStrokeStyle(SOLID);
        setFont(Font.getDefaultFont());
    }

    public Graphics(Bitmap bitmap) {
        this(bitmap != null && !bitmap.isRecycled() ? new Canvas(bitmap) : null);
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

    public Font getFont() {
        return currentFont;
    }

    public void setFont(Font font) {
        this.currentFont = font != null ? font : Font.getDefaultFont();
        float textSize = currentFont.getSize() == Font.SIZE_LARGE ? 18f
                : (currentFont.getSize() == Font.SIZE_SMALL ? 11f : 14f);
        paint.setTextSize(textSize);

        Typeface base = (currentFont.getFace() == Font.FACE_MONOSPACE)
                ? Typeface.MONOSPACE
                : Typeface.SANS_SERIF;
        int tfStyle = Typeface.NORMAL;
        boolean bold = (currentFont.getStyle() & Font.STYLE_BOLD) != 0;
        boolean italic = (currentFont.getStyle() & Font.STYLE_ITALIC) != 0;
        if (bold && italic) {
            tfStyle = Typeface.BOLD_ITALIC;
        } else if (bold) {
            tfStyle = Typeface.BOLD;
        } else if (italic) {
            tfStyle = Typeface.ITALIC;
        }
        try {
            paint.setTypeface(Typeface.create(base, tfStyle));
        } catch (Throwable ignored) {
            paint.setTypeface(base);
        }
        paint.setUnderlineText((currentFont.getStyle() & Font.STYLE_UNDERLINED) != 0);
    }

    public void setStrokeStyle(int style) {
        this.strokeStyle = (style == DOTTED) ? DOTTED : SOLID;
        if (this.strokeStyle == DOTTED) {
            paint.setPathEffect(new DashPathEffect(new float[]{4f, 4f}, 0f));
        } else {
            paint.setPathEffect(null);
        }
    }

    public int getStrokeStyle() {
        return strokeStyle;
    }

    public void translate(int x, int y) {
        this.translateX += x;
        this.translateY += y;
        if (canvas != null) {
            canvas.translate(x, y);
        }
    }

    public int getTranslateX() {
        return translateX;
    }

    public int getTranslateY() {
        return translateY;
    }

    public int getClipX() {
        return clipX;
    }

    public int getClipY() {
        return clipY;
    }

    public int getClipWidth() {
        return clipWidth;
    }

    public int getClipHeight() {
        return clipHeight;
    }

    public void clipRect(int x, int y, int width, int height) {
        int nx1 = Math.max(clipX, x);
        int ny1 = Math.max(clipY, y);
        int nx2 = Math.min(clipX + clipWidth, x + Math.max(0, width));
        int ny2 = Math.min(clipY + clipHeight, y + Math.max(0, height));
        clipX = nx1;
        clipY = ny1;
        clipWidth = Math.max(0, nx2 - nx1);
        clipHeight = Math.max(0, ny2 - ny1);
        if (canvas != null) {
            canvas.clipRect(new Rect(clipX, clipY, clipX + clipWidth, clipY + clipHeight));
        }
    }

    public void setClip(int x, int y, int width, int height) {
        clipX = x;
        clipY = y;
        clipWidth = Math.max(0, width);
        clipHeight = Math.max(0, height);
        if (canvas != null) {
            if (baseSaveCount > 0 && canvas.getSaveCount() > baseSaveCount) {
                canvas.restoreToCount(baseSaveCount);
                canvas.save();
                canvas.translate(translateX, translateY);
            }
            canvas.clipRect(new Rect(clipX, clipY, clipX + clipWidth, clipY + clipHeight));
        }
    }

    public void drawLine(int x1, int y1, int x2, int y2) {
        if (canvas == null) return;
        paint.setStyle(Paint.Style.STROKE);
        canvas.drawLine(x1, y1, x2, y2, paint);
    }

    public void drawRect(int x, int y, int width, int height) {
        if (canvas == null) return;
        paint.setStyle(Paint.Style.STROKE);
        canvas.drawRect(x, y, x + width, y + height, paint);
    }

    public void fillRect(int x, int y, int width, int height) {
        if (canvas == null) return;
        paint.setStyle(Paint.Style.FILL);
        canvas.drawRect(x, y, x + width, y + height, paint);
    }

    public void drawRoundRect(int x, int y, int width, int height, int arcWidth, int arcHeight) {
        if (canvas == null) return;
        paint.setStyle(Paint.Style.STROKE);
        canvas.drawRoundRect(new RectF(x, y, x + width, y + height), arcWidth / 2f, arcHeight / 2f, paint);
    }

    public void fillRoundRect(int x, int y, int width, int height, int arcWidth, int arcHeight) {
        if (canvas == null) return;
        paint.setStyle(Paint.Style.FILL);
        canvas.drawRoundRect(new RectF(x, y, x + width, y + height), arcWidth / 2f, arcHeight / 2f, paint);
    }

    public void drawArc(int x, int y, int width, int height, int startAngle, int arcAngle) {
        if (canvas == null) return;
        paint.setStyle(Paint.Style.STROKE);
        canvas.drawArc(new RectF(x, y, x + width, y + height), -startAngle, -arcAngle, false, paint);
    }

    public void fillArc(int x, int y, int width, int height, int startAngle, int arcAngle) {
        if (canvas == null) return;
        paint.setStyle(Paint.Style.FILL);
        canvas.drawArc(new RectF(x, y, x + width, y + height), -startAngle, -arcAngle, true, paint);
    }

    public void fillTriangle(int x1, int y1, int x2, int y2, int x3, int y3) {
        if (canvas == null) return;
        paint.setStyle(Paint.Style.FILL);
        Path path = new Path();
        path.moveTo(x1, y1);
        path.lineTo(x2, y2);
        path.lineTo(x3, y3);
        path.close();
        canvas.drawPath(path, paint);
    }

    public void drawString(String str, int x, int y, int anchor) {
        if (canvas == null || str == null) return;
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

    public void drawSubstring(String str, int offset, int len, int x, int y, int anchor) {
        if (str == null || len <= 0) return;
        int start = Math.max(0, Math.min(offset, str.length()));
        int end = Math.min(str.length(), start + len);
        drawString(str.substring(start, end), x, y, anchor);
    }

    public void drawChar(char character, int x, int y, int anchor) {
        drawString(String.valueOf(character), x, y, anchor);
    }

    public void drawChars(char[] data, int offset, int length, int x, int y, int anchor) {
        if (data == null || length <= 0) return;
        int start = Math.max(0, Math.min(offset, data.length));
        int count = Math.max(0, Math.min(length, data.length - start));
        drawString(new String(data, start, count), x, y, anchor);
    }

    public void drawImage(Image img, int x, int y, int anchor) {
        if (img == null) return;
        drawImage(img.getBitmap(), x, y, anchor);
    }

    public void drawImage(Bitmap img, int x, int y, int anchor) {
        if (canvas == null || img == null || img.isRecycled()) return;
        paint.setStyle(Paint.Style.FILL);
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

    public void copyArea(int xSrc, int ySrc, int width, int height,
                         int xDest, int yDest, int anchor) {
        if (canvas == null || width <= 0 || height <= 0) return;
        int cw = canvas.getWidth();
        int ch = canvas.getHeight();
        if (cw <= 0 || ch <= 0) return;

        int sx = Math.max(0, Math.min(xSrc + translateX, cw));
        int sy = Math.max(0, Math.min(ySrc + translateY, ch));
        int sw = Math.min(width, cw - sx);
        int sh = Math.min(height, ch - sy);
        if (sw <= 0 || sh <= 0) return;

        float dstX = xDest;
        float dstY = yDest;
        if ((anchor & RIGHT) != 0) dstX -= width;
        else if ((anchor & HCENTER) != 0) dstX -= width / 2f;
        if ((anchor & BOTTOM) != 0) dstY -= height;
        else if ((anchor & VCENTER) != 0) dstY -= height / 2f;

        // Android Canvas không hỗ trợ đọc ngược pixel trực tiếp nên giữ an toàn không gây lỗi
        canvas.save();
        canvas.clipRect(dstX, dstY, dstX + sw, dstY + sh);
        canvas.drawColor(Color.TRANSPARENT);
        canvas.restore();
    }

    public void drawRegion(Image src, int xSrc, int ySrc, int width, int height,
                           int transform, int xDest, int yDest, int anchor) {
        if (canvas == null || src == null || src.getBitmap() == null || width <= 0 || height <= 0) return;
        Bitmap bmp = src.getBitmap();
        if (bmp.isRecycled()) return;

        int safeX = Math.max(0, Math.min(xSrc, bmp.getWidth()));
        int safeY = Math.max(0, Math.min(ySrc, bmp.getHeight()));
        int safeW = Math.max(1, Math.min(width, bmp.getWidth() - safeX));
        int safeH = Math.max(1, Math.min(height, bmp.getHeight() - safeY));

        Bitmap region = null;
        Bitmap transformed = null;
        try {
            region = Bitmap.createBitmap(bmp, safeX, safeY, safeW, safeH);
            Matrix matrix = new Matrix();
            switch (transform) {
                case TRANS_MIRROR:
                    matrix.preScale(-1f, 1f);
                    break;
                case TRANS_ROT180:
                    matrix.preRotate(180f);
                    break;
                case TRANS_MIRROR_ROT180:
                    matrix.preScale(1f, -1f);
                    break;
                case TRANS_ROT90:
                    matrix.preRotate(90f);
                    break;
                case TRANS_ROT270:
                    matrix.preRotate(270f);
                    break;
                case TRANS_MIRROR_ROT90:
                    matrix.preRotate(90f);
                    matrix.preScale(-1f, 1f);
                    break;
                case TRANS_MIRROR_ROT270:
                    matrix.preRotate(270f);
                    matrix.preScale(-1f, 1f);
                    break;
                case TRANS_NONE:
                default:
                    break;
            }

            if (matrix.isIdentity()) {
                transformed = region;
            } else {
                RectF bounds = new RectF(0f, 0f, safeW, safeH);
                matrix.mapRect(bounds);
                matrix.postTranslate(-bounds.left, -bounds.top);
                transformed = Bitmap.createBitmap(region, 0, 0, safeW, safeH, matrix, false);
            }

            int outW = transformed.getWidth();
            int outH = transformed.getHeight();
            float drawX = xDest;
            float drawY = yDest;
            if ((anchor & RIGHT) != 0) drawX -= outW;
            else if ((anchor & HCENTER) != 0) drawX -= outW / 2f;
            if ((anchor & BOTTOM) != 0) drawY -= outH;
            else if ((anchor & VCENTER) != 0) drawY -= outH / 2f;

            paint.setStyle(Paint.Style.FILL);
            canvas.drawBitmap(transformed, drawX, drawY, paint);
        } catch (Throwable ignored) {
        } finally {
            if (transformed != null && transformed != region && !transformed.isRecycled()) {
                try {
                    transformed.recycle();
                } catch (Throwable ignored) {
                }
            }
            if (region != null && region != bmp && !region.isRecycled()) {
                try {
                    region.recycle();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    public void drawRGB(int[] rgbData, int offset, int scanlength, int x, int y,
                        int width, int height, boolean processAlpha) {
        if (canvas == null || rgbData == null || width <= 0 || height <= 0 || scanlength == 0) return;
        long rowSpan = (long) (height - 1) * scanlength;
        long minIndex = (long) offset + Math.min(0L, rowSpan);
        long maxIndex = (long) offset + Math.max(0L, rowSpan) + width - 1L;
        if (minIndex < 0L || maxIndex >= rgbData.length) return;

        Bitmap bmp = null;
        try {
            int[] pixels;
            int outOffset;
            if (scanlength > 0 && processAlpha) {
                pixels = rgbData;
                outOffset = offset;
            } else {
                pixels = new int[width * height];
                for (int row = 0; row < height; row++) {
                    long srcRowStart = (long) offset + (long) row * scanlength;
                    int dstRowStart = row * width;
                    for (int col = 0; col < width; col++) {
                        int argb = rgbData[(int) (srcRowStart + col)];
                        pixels[dstRowStart + col] = processAlpha ? argb : (0xFF000000 | argb);
                    }
                }
                scanlength = width;
                outOffset = 0;
            }
            bmp = Bitmap.createBitmap(
                    pixels,
                    outOffset,
                    scanlength,
                    width,
                    height,
                    Bitmap.Config.ARGB_8888
            );
            paint.setStyle(Paint.Style.FILL);
            canvas.drawBitmap(bmp, x, y, paint);
        } catch (Throwable ignored) {
        } finally {
            if (bmp != null && !bmp.isRecycled()) {
                try {
                    bmp.recycle();
                } catch (Throwable ignored) {
                }
            }
        }
    }
}
