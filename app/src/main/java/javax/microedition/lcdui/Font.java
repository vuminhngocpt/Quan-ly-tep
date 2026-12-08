package javax.microedition.lcdui;

import android.graphics.Paint;
import android.graphics.Typeface;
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
    private static final Font DEFAULT_FONT = getFont(FACE_SYSTEM, STYLE_PLAIN, SIZE_MEDIUM);

    private final int face;
    private final int style;
    private final int size;
    private final Paint measurePaint;

    private Font(int face, int style, int size) {
        this.face = normalizeFace(face);
        this.style = normalizeStyle(style);
        this.size = normalizeSize(size);
        this.measurePaint = createMeasurePaint(this.face, this.style, this.size);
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

    private static Paint createMeasurePaint(int face, int style, int size) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float textSize = (size == SIZE_LARGE) ? 18f : ((size == SIZE_SMALL) ? 11f : 14f);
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
        p.setTypeface(Typeface.create(base, tfStyle));
        p.setUnderlineText((style & STYLE_UNDERLINED) != 0);
        return p;
    }

    public static Font getDefaultFont() {
        return DEFAULT_FONT;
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
        Paint.FontMetrics fm = measurePaint.getFontMetrics();
        int measured = Math.round(fm.descent - fm.ascent);
        if (measured > 0) {
            return measured;
        }
        if (size == SIZE_LARGE) return 20;
        if (size == SIZE_SMALL) return 12;
        return 16;
    }

    public int getBaselinePosition() {
        Paint.FontMetrics fm = measurePaint.getFontMetrics();
        int baseline = Math.round(-fm.ascent);
        return baseline > 0 ? baseline : Math.max(1, getHeight() - 3);
    }

    public int stringWidth(String str) {
        if (str == null || str.isEmpty()) return 0;
        return Math.max(0, Math.round(measurePaint.measureText(str)));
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
}
