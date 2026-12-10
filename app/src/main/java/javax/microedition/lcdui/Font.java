package javax.microedition.lcdui;

import android.graphics.Paint;
import android.graphics.Typeface;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

public final class Font {
    public static final int STYLE_PLAIN = 0;
    public static final int STYLE_BOLD = 1;
    public static final int STYLE_ITALIC = 2;
    public static final int STYLE_UNDERLINED = 4;

    public static final int SIZE_MEDIUM = 0;
    public static final int SIZE_SMALL = 8;
    public static final int SIZE_LARGE = 16;

    public static final int FACE_SYSTEM = 0;
    public static final int FACE_MONOSPACE = 32;
    public static final int FACE_PROPORTIONAL = 64;

    private static final int VALID_STYLE_MASK = STYLE_BOLD | STYLE_ITALIC | STYLE_UNDERLINED;
    private static final ConcurrentHashMap<Integer, Font> FONT_CACHE = new ConcurrentHashMap<>();

    private final int face;
    private final int style;
    private final int size;
    private volatile Paint measurePaint;

    private Font(int face, int style, int size) {
        this.face = face;
        this.style = style;
        this.size = size;
    }

    private static int normalizeFace(int face) {
        if (face == FACE_MONOSPACE || face == FACE_PROPORTIONAL || face == FACE_SYSTEM) {
            return face;
        }
        return FACE_SYSTEM;
    }

    private static int normalizeStyle(int style) {
        int masked = style & VALID_STYLE_MASK;
        return masked == 0 ? STYLE_PLAIN : masked;
    }

    private static int normalizeSize(int size) {
        if (size == SIZE_SMALL || size == SIZE_LARGE || size == SIZE_MEDIUM) {
            return size;
        }
        return SIZE_MEDIUM;
    }

    private static float sizeToPixel(int size) {
        if (size == SIZE_LARGE) return 18f;
        if (size == SIZE_SMALL) return 11f;
        return 14f;
    }

    private Paint getOrCreateMeasurePaint() {
        Paint existing = measurePaint;
        if (existing != null) {
            return existing;
        }
        synchronized (this) {
            if (measurePaint != null) {
                return measurePaint;
            }
            Paint p = createMeasurePaintSafe(face, style, size);
            measurePaint = p;
            return p;
        }
    }

    private static Paint createMeasurePaintSafe(int face, int style, int size) {
        float textSize = sizeToPixel(size);
        try {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setTextSize(textSize);

            Typeface base = (face == FACE_MONOSPACE) ? Typeface.MONOSPACE : Typeface.SANS_SERIF;
            int tfStyle = Typeface.NORMAL;
            boolean bold = (style & STYLE_BOLD) != 0;
            boolean italic = (style & STYLE_ITALIC) != 0;
            if (bold && italic) {
                tfStyle = Typeface.BOLD_ITALIC;
            } else if (bold) {
                tfStyle = Typeface.BOLD;
            } else if (italic) {
                tfStyle = Typeface.ITALIC;
            }

            Typeface createdTypeface;
            try {
                createdTypeface = Typeface.create(base, tfStyle);
            } catch (Throwable ignored) {
                createdTypeface = base;
            }
            if (createdTypeface != null) {
                try {
                    p.setTypeface(createdTypeface);
                } catch (Throwable ignored) {
                }
            }
            try {
                p.setUnderlineText((style & STYLE_UNDERLINED) != 0);
            } catch (Throwable ignored) {
            }
            return p;
        } catch (Throwable ignored) {
            Paint fallback = new Paint();
            fallback.setTextSize(textSize);
            return fallback;
        }
    }

    public static Font getDefaultFont() {
        return getFont(FACE_SYSTEM, STYLE_PLAIN, SIZE_MEDIUM);
    }

    public static Font getFont(int style) {
        return getFont(FACE_SYSTEM, style, SIZE_MEDIUM);
    }

    public static Font getFont(int face, int style, int size) {
        int f = normalizeFace(face);
        int st = normalizeStyle(style);
        int sz = normalizeSize(size);
        int key = (f << 16) | (st << 8) | sz;
        Font cached = FONT_CACHE.get(key);
        if (cached != null) {
            return cached;
        }
        Font created = new Font(f, st, sz);
        Font existing = FONT_CACHE.putIfAbsent(key, created);
        return existing != null ? existing : created;
    }

    public int getFace() {
        return face;
    }

    public int getStyle() {
        return style;
    }

    public int getSize() {
        return size;
    }

    public boolean isPlain() {
        return style == STYLE_PLAIN;
    }

    public boolean isBold() {
        return (style & STYLE_BOLD) != 0;
    }

    public boolean isItalic() {
        return (style & STYLE_ITALIC) != 0;
    }

    public boolean isUnderlined() {
        return (style & STYLE_UNDERLINED) != 0;
    }

    public int getHeight() {
        try {
            Paint.FontMetrics fm = getOrCreateMeasurePaint().getFontMetrics();
            int measured = Math.round(fm.descent - fm.ascent);
            if (measured > 0) {
                return measured;
            }
        } catch (Throwable ignored) {
        }
        if (size == SIZE_LARGE) return 20;
        if (size == SIZE_SMALL) return 12;
        return 16;
    }

    public int getBaselinePosition() {
        try {
            Paint.FontMetrics fm = getOrCreateMeasurePaint().getFontMetrics();
            int baseline = Math.round(-fm.ascent);
            if (baseline > 0) {
                return baseline;
            }
        } catch (Throwable ignored) {
        }
        return Math.max(1, getHeight() - 3);
    }

    public int stringWidth(String str) {
        if (str == null || str.isEmpty()) return 0;
        try {
            return Math.max(0, Math.round(getOrCreateMeasurePaint().measureText(str)));
        } catch (Throwable ignored) {
            return str.length() * (size == SIZE_LARGE ? 10 : (size == SIZE_SMALL ? 6 : 8));
        }
    }

    public int substringWidth(String str, int offset, int len) {
        if (str == null || len <= 0 || str.isEmpty()) return 0;
        int start = Math.max(0, Math.min(offset, str.length()));
        int end = Math.min(str.length(), start + len);
        if (end <= start) return 0;
        return stringWidth(str.substring(start, end));
    }

    public int charWidth(char ch) {
        return stringWidth(String.valueOf(ch));
    }

    public int charsWidth(char[] ch, int offset, int length) {
        if (ch == null || length <= 0 || ch.length == 0) return 0;
        int start = Math.max(0, Math.min(offset, ch.length));
        int count = Math.max(0, Math.min(length, ch.length - start));
        if (count <= 0) return 0;
        return stringWidth(new String(ch, start, count));
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Font)) return false;
        Font font = (Font) o;
        return face == font.face && style == font.style && size == font.size;
    }

    @Override
    public int hashCode() {
        return Objects.hash(face, style, size);
    }

    @Override
    public String toString() {
        return "Font{face=" + face + ", style=" + style + ", size=" + size + "}";
    }
}
