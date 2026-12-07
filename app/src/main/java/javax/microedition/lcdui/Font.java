package javax.microedition.lcdui;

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

    private static final Font DEFAULT_FONT = new Font(FACE_SYSTEM, STYLE_PLAIN, SIZE_MEDIUM);

    private final int face;
    private final int style;
    private final int size;

    private Font(int face, int style, int size) {
        this.face = face;
        this.style = style;
        this.size = size;
    }

    public static Font getDefaultFont() {
        return DEFAULT_FONT;
    }

    public static Font getFont(int face, int style, int size) {
        if (face == FACE_SYSTEM && style == STYLE_PLAIN && size == SIZE_MEDIUM) {
            return DEFAULT_FONT;
        }
        return new Font(face, style, size);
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
        if (size == SIZE_LARGE) return 20;
        if (size == SIZE_SMALL) return 12;
        return 16;
    }

    public int getBaselinePosition() {
        return getHeight() - 3;
    }

    public int stringWidth(String str) {
        if (str == null) return 0;
        int charWidth = (size == SIZE_LARGE) ? 10 : ((size == SIZE_SMALL) ? 6 : 8);
        return str.length() * charWidth;
    }

    public int substringWidth(String str, int offset, int len) {
        if (str == null || len <= 0) return 0;
        int start = Math.max(0, Math.min(offset, str.length()));
        int end = Math.min(str.length(), start + len);
        return stringWidth(str.substring(start, end));
    }

    public int charWidth(char ch) {
        return (size == SIZE_LARGE) ? 10 : ((size == SIZE_SMALL) ? 6 : 8);
    }

    public int charsWidth(char[] ch, int offset, int length) {
        if (ch == null || length <= 0) return 0;
        int start = Math.max(0, Math.min(offset, ch.length));
        int count = Math.max(0, Math.min(length, ch.length - start));
        return stringWidth(new String(ch, start, count));
    }
}
